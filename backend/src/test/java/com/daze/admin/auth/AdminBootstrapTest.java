package com.daze.admin.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.admin.AdminProperties;
import com.daze.audit.AuditService;
import com.daze.email.LoggingEmailSender;
import com.daze.support.AdminTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(OutputCaptureExtension.class)
class AdminBootstrapTest extends AdminTestSupport {

    @Autowired AdminProperties props;
    @Autowired AdminTokenService tokens;
    @Autowired AdminEmails adminEmails;
    @Autowired AuditService audit;
    @Autowired TransactionTemplate tx;
    @Autowired LoggingEmailSender emails;

    private AdminBootstrap bootstrap(String email) {
        AdminProperties withEmail = new AdminProperties(props.path(), props.totpKey(), "", email);
        return new AdminBootstrap(withEmail, tokens, adminEmails, audit, jdbc, tx);
    }

    private long liveInvites(String email) {
        return jdbc.sql("""
                        select count(*) from admin_tokens
                        where type = 'INVITE' and email = :e and used_at is null and revoked_at is null and expires_at > now()""")
                .param("e", email).query(Long.class).single();
    }

    /** Other tests leave admins behind: takes them out of the count while {@code work} runs. */
    private void withNoActiveAdmins(ThrowingRunnable work) throws Exception {
        List<UUID> active = jdbc.sql("""
                        update users set status = 'DISABLED'
                        where role = 'ADMIN' and status = 'ACTIVE' and mfa_enabled and deleted_at is null
                        returning id""").query(UUID.class).list();
        try {
            work.run();
        } finally {
            if (!active.isEmpty()) {
                jdbc.sql("update users set status = 'ACTIVE' where id in (:ids)").param("ids", active).update();
            }
        }
    }

    interface ThrowingRunnable {
        void run() throws Exception;
    }

    @Test
    void sendsOneInviteWhenNoAdmins(CapturedOutput output) throws Exception {
        String email = uniqueAdminEmail();
        withNoActiveAdmins(() -> {
            bootstrap("  " + email.toUpperCase() + " ").run(null);
            bootstrap(email).run(null);
        });
        assertThat(liveInvites(email)).isEqualTo(1);
        assertThat(emails.count(email, "admin")).isEqualTo(1);
        assertThat(emails.latestTo(email).orElseThrow().html()).contains("/test-admin-path-0123456789/invite/");
        assertThat(jdbc.sql("select count(*) from audit_log where action = :a and admin_user_id is null and after->>'email' = :e")
                .param("a", AuditService.Actions.ADMIN_INVITED).param("e", email).query(Long.class).single()).isEqualTo(1);
        assertThat(output).contains("bootstrap admin invite sent").doesNotContain(email);
    }

    @Test
    void doesNothingWhenAdminExists() throws Exception {
        createAdmin(uniqueAdminEmail(), ADMIN_PASSWORD);
        String email = uniqueAdminEmail();
        bootstrap(email).run(null);
        assertThat(liveInvites(email)).isZero();
        assertThat(emails.latestTo(email)).isEmpty();
    }

    @Test
    void doesNothingWithoutAnAddressUnconfiguredOrForAnExistingAccount() throws Exception {
        String email = uniqueAdminEmail();
        String customer = uniqueEmail();
        jdbc.sql("insert into users (email, password_hash, full_name) values (:e, 'x', 'Riya Sharma')").param("e", customer).update();
        withNoActiveAdmins(() -> {
            new AdminBootstrap(new AdminProperties(props.path(), "", "", email), tokens, adminEmails, audit, jdbc, tx).run(null);
            bootstrap("").run(null);
            bootstrap(customer).run(null);
        });
        assertThat(liveInvites(email)).isZero();
        assertThat(liveInvites(customer)).isZero();
    }

    /** docs/admin-setup.md, "The only admin is locked out": the row stays (the audit log refers to it) under another email. */
    @Test
    void documentedOnlyAdminRecoverySendsANewInvite() throws Exception {
        String email = uniqueAdminEmail();
        createAdmin(email, ADMIN_PASSWORD);
        UUID id = adminId(email);
        audit.recordNow(id, AuditService.Actions.ORDER_VIEWED, "order", "DZ-000000-TEST", null, null);
        // the row can't simply be deleted
        assertThatThrownBy(() -> jdbc.sql("delete from users where id = :id").param("id", id).update())
                .isInstanceOf(DataIntegrityViolationException.class);
        withNoActiveAdmins(() -> {
            bootstrap(email).run(null);
            assertThat(liveInvites(email)).isZero(); // the old account still holds the address
        });
        jdbc.sql("""
                        update users set email = 'locked-out-' || id || '@invalid', status = 'DISABLED', mfa_enabled = false
                        where email = :e and role = 'ADMIN'""")
                .param("e", email).update();
        withNoActiveAdmins(() -> bootstrap(email).run(null));
        assertThat(liveInvites(email)).isEqualTo(1);
        assertThat(emails.latestTo(email).orElseThrow().html()).contains("/test-admin-path-0123456789/invite/");
    }
}
