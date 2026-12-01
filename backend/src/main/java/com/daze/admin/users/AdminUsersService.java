package com.daze.admin.users;

import com.daze.admin.auth.AdminEmails;
import com.daze.admin.auth.AdminTokenService;
import com.daze.admin.auth.RecoveryCodes;
import com.daze.admin.auth.dto.EnrolFinish;
import com.daze.admin.users.dto.AdminAccount;
import com.daze.admin.users.dto.AdminList;
import com.daze.admin.users.dto.PendingInvite;
import com.daze.audit.AuditService;
import com.daze.common.ConflictException;
import com.daze.common.ForbiddenException;
import com.daze.common.NotFoundException;
import com.daze.security.SessionInvalidator;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Managing admins: invites, removal and 2-step verification resets, plus regenerating one's own recovery codes. Each
 * write and its audit row commit together; emails and session ends follow the commit.
 *
 * <p>Removing an admin or resetting their 2-step verification first locks every admin who can sign in (plus the
 * target) in id order, so two admins acting on each other at once are serialised: the second sees the first's change
 * and is refused rather than leaving nobody able to sign in.
 */
@Service
public class AdminUsersService {

    static final String EMAIL_TAKEN = "this email already has a Dazé account — invite a different address";
    static final String SELF_REVOKE = "you can't remove yourself";
    static final String LAST_ADMIN = "there must always be at least one admin";
    static final String SELF_RESET = "ask another admin to reset your 2-step verification";
    static final String REMOVED = "this admin has been removed";
    static final String NO_ACCESS = "you no longer have admin access";
    private static final String NOT_FOUND = "admin not found";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AdminTokenService tokens;
    private final AdminEmails emails;
    private final AuditService audit;
    private final SessionInvalidator sessions;
    private final Clock clock;

    AdminUsersService(JdbcClient jdbc, TransactionTemplate tx, AdminTokenService tokens, AdminEmails emails, AuditService audit,
            SessionInvalidator sessions, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.tokens = tokens;
        this.emails = emails;
        this.audit = audit;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** One admin row under lock: {@code canSignIn} = active and MFA-enabled. */
    private record Locked(UUID id, String email, String status, boolean canSignIn) {}

    public AdminList list() {
        List<AdminAccount> admins = jdbc.sql("""
                        select u.id, u.email, u.full_name, u.status, u.mfa_enabled, u.created_at,
                               (select max(d.last_seen_at) from admin_devices d where d.user_id = u.id) as last_seen_at
                        from users u
                        where u.role = 'ADMIN' and u.deleted_at is null
                        order by u.created_at, u.id""")
                .query((rs, i) -> new AdminAccount(rs.getObject("id", UUID.class), rs.getString("email"),
                        rs.getString("full_name"), rs.getString("status"), rs.getBoolean("mfa_enabled"),
                        instant(rs, "last_seen_at"), instant(rs, "created_at")))
                .list();
        List<PendingInvite> invites = jdbc.sql("""
                        select id, email, created_at, expires_at from admin_tokens
                        where type = 'INVITE' and used_at is null and revoked_at is null and expires_at > :now
                        order by created_at desc, id""")
                .param("now", Timestamp.from(clock.instant()))
                .query((rs, i) -> new PendingInvite(rs.getObject("id", UUID.class), rs.getString("email"),
                        instant(rs, "created_at"), instant(rs, "expires_at")))
                .list();
        return new AdminList(admins, invites);
    }

    /** Invites a new admin. The email (already normalised) must not belong to any account. */
    public PendingInvite invite(UUID actor, String email) {
        Instant now = clock.instant();
        AdminTokenService.Issued issued = tx.execute(status -> {
            requireActiveActor(actor);
            if (jdbc.sql("select exists (select 1 from users where email = :e)").param("e", email).query(Boolean.class).single()) {
                throw new ConflictException(EMAIL_TAKEN);
            }
            AdminTokenService.Issued created = tokens.create(AdminTokenService.INVITE, email, null, actor);
            audit.record(actor, AuditService.Actions.ADMIN_INVITED, "admin_invite", created.id().toString(), null,
                    Map.of("email", email));
            return created;
        });
        emails.invite(email, issued.raw());
        return new PendingInvite(issued.id(), email, now, now.plus(AdminTokenService.TTL));
    }

    public void revokeInvite(UUID actor, UUID inviteId) {
        tx.executeWithoutResult(status -> {
            requireActiveActor(actor);
            String email = tokens.revokeInvite(inviteId);
            if (email == null) {
                throw new NotFoundException("invite not found");
            }
            audit.record(actor, AuditService.Actions.ADMIN_INVITE_REVOKED, "admin_invite", inviteId.toString(), null,
                    Map.of("email", email));
        });
    }

    /** Disables an admin and ends their sessions. Never oneself, never the last admin who can sign in. */
    public void revoke(UUID actor, UUID target) {
        if (actor.equals(target)) {
            throw new ConflictException(SELF_REVOKE);
        }
        tx.executeWithoutResult(status -> {
            List<Locked> rows = lockAdmins(target);
            Locked t = rows.stream().filter(r -> r.id().equals(target)).findFirst()
                    .orElseThrow(() -> new NotFoundException(NOT_FOUND));
            long canSignIn = rows.stream().filter(Locked::canSignIn).count();
            if (t.canSignIn() && canSignIn <= 1) {
                throw new ConflictException(LAST_ADMIN);
            }
            requireAmong(rows, actor);
            if (!"ACTIVE".equals(t.status())) {
                return; // already removed: nothing to write, but their sessions are ended again below
            }
            jdbc.sql("update users set status = 'DISABLED' where id = :id").param("id", target).update();
            tokens.revokeAllFor(target);
            audit.record(actor, AuditService.Actions.ADMIN_REVOKED, "user", target.toString(),
                    Map.of("status", "ACTIVE"), Map.of("status", "DISABLED"));
        });
        sessions.invalidateAll(target);
    }

    /**
     * Clears an admin's authenticator secret and recovery codes, ends their sessions and emails them a link to set
     * 2-step verification up again (with their current password). Never oneself.
     */
    public void reset2fa(UUID actor, UUID target) {
        if (actor.equals(target)) {
            throw new ConflictException(SELF_RESET);
        }
        AdminTokenService.Issued issued = tx.execute(status -> {
            List<Locked> rows = lockAdmins(target);
            Locked t = rows.stream().filter(r -> r.id().equals(target)).findFirst()
                    .orElseThrow(() -> new NotFoundException(NOT_FOUND));
            requireAmong(rows, actor);
            if (!"ACTIVE".equals(t.status())) {
                throw new ConflictException(REMOVED);
            }
            jdbc.sql("update users set totp_secret_enc = null, mfa_enabled = false, totp_last_step = null where id = :id")
                    .param("id", target).update();
            jdbc.sql("delete from admin_recovery_codes where user_id = :id").param("id", target).update();
            AdminTokenService.Issued created = tokens.create(AdminTokenService.ENROL, t.email(), target, actor);
            audit.record(actor, AuditService.Actions.ADMIN_2FA_RESET, "user", target.toString(), null, null);
            return created;
        });
        sessions.invalidateAll(target);
        emails.enrol(target, issued.raw());
    }

    /** 10 new recovery codes for the signed-in admin; the old ones stop working. */
    public EnrolFinish regenerateRecoveryCodes(UUID actor) {
        List<String> codes = RecoveryCodes.generate();
        tx.executeWithoutResult(status -> {
            requireActiveActor(actor);
            jdbc.sql("delete from admin_recovery_codes where user_id = :id").param("id", actor).update();
            for (String code : codes) {
                jdbc.sql("insert into admin_recovery_codes (user_id, code_hash) values (:id, :h)")
                        .param("id", actor).param("h", RecoveryCodes.hash(code)).update();
            }
            audit.record(actor, AuditService.Actions.RECOVERY_CODES_REGENERATED, "user", actor.toString(), null,
                    Map.of("count", codes.size()));
        });
        return new EnrolFinish(codes);
    }

    /**
     * Locks, in id order, every admin who can sign in plus the target. A row changed by a parallel transaction is
     * re-read after its lock is released, so the result reflects that transaction's commit.
     */
    private List<Locked> lockAdmins(UUID target) {
        return jdbc.sql("""
                        select id, email, status, (status = 'ACTIVE' and mfa_enabled) as can_sign_in
                        from users
                        where role = 'ADMIN' and deleted_at is null
                          and ((status = 'ACTIVE' and mfa_enabled) or id = :target)
                        order by id
                        for update""")
                .param("target", target)
                .query((rs, i) -> new Locked(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("status"),
                        rs.getBoolean("can_sign_in")))
                .list();
    }

    private static void requireAmong(List<Locked> rows, UUID actor) {
        if (rows.stream().noneMatch(r -> r.id().equals(actor) && r.canSignIn())) {
            throw new ForbiddenException(NO_ACCESS);
        }
    }

    /** The acting admin must still be an active, MFA-enabled admin (removed or reset since signing in → 403). */
    private void requireActiveActor(UUID actor) {
        boolean active = jdbc.sql("""
                        select exists (select 1 from users
                                       where id = :id and role = 'ADMIN' and status = 'ACTIVE' and mfa_enabled
                                         and deleted_at is null)""")
                .param("id", actor).query(Boolean.class).single();
        if (!active) {
            throw new ForbiddenException(NO_ACCESS);
        }
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
