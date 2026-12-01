package com.daze.admin.auth;

import com.daze.admin.AdminProperties;
import com.daze.audit.AuditService;
import com.daze.common.TextSanitizer;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The first admin. At startup, when {@code ADMIN_BOOTSTRAP_EMAIL} is set, the console is configured, nobody can sign in
 * as an admin (no active, MFA-enabled admin) and that address has no live invite and no account, it issues an invite
 * and emails it. Logs never contain the address.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AdminProperties props;
    private final AdminTokenService tokens;
    private final AdminEmails emails;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;

    AdminBootstrap(AdminProperties props, AdminTokenService tokens, AdminEmails emails, AuditService audit, JdbcClient jdbc,
            TransactionTemplate tx) {
        this.props = props;
        this.tokens = tokens;
        this.emails = emails;
        this.audit = audit;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        String email = TextSanitizer.normaliseEmail(props.bootstrapEmail());
        if (email == null || email.isEmpty() || !props.configured()) {
            return;
        }
        try {
            AdminTokenService.Issued issued = tx.execute(status -> {
                tokens.lock(AdminTokenService.INVITE, email); // a second instance starting at once waits here
                if (adminExists() || tokens.hasLive(AdminTokenService.INVITE, email) || accountExists(email)) {
                    return null;
                }
                AdminTokenService.Issued created = tokens.create(AdminTokenService.INVITE, email, null, null);
                audit.record(null, AuditService.Actions.ADMIN_INVITED, "admin_invite", created.id().toString(), null,
                        Map.of("email", email, "bootstrap", true));
                return created;
            });
            if (issued == null) {
                return;
            }
            if (emails.sendInvite(email, issued.raw())) {
                log.info("bootstrap admin invite sent");
            } else {
                log.warn("bootstrap admin invite created but its email failed");
            }
        } catch (RuntimeException e) {
            // never stops the shop from starting
            log.warn("bootstrap admin invite failed: {}", e.getClass().getSimpleName());
        }
    }

    private boolean adminExists() {
        return jdbc.sql("""
                        select exists (select 1 from users
                                       where role = 'ADMIN' and status = 'ACTIVE' and mfa_enabled and deleted_at is null)""")
                .query(Boolean.class).single();
    }

    private boolean accountExists(String email) {
        return jdbc.sql("select exists (select 1 from users where email = :e)").param("e", email).query(Boolean.class).single();
    }
}
