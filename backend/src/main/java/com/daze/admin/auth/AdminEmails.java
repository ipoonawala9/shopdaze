package com.daze.admin.auth;

import com.daze.admin.AdminProperties;
import com.daze.config.DazeProperties;
import com.daze.email.EmailSender;
import com.daze.email.EmailTemplates;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Emails to admins. Sends after the surrounding transaction commits (or straight away when there is none); a failed
 * send is logged without the address, never thrown, so it can't undo a sign-in.
 */
@Component
public class AdminEmails {

    private static final Logger log = LoggerFactory.getLogger(AdminEmails.class);

    private final JdbcClient jdbc;
    private final EmailSender email;
    private final EmailTemplates templates;
    private final Clock clock;
    private final DazeProperties daze;
    private final AdminProperties admin;

    AdminEmails(JdbcClient jdbc, EmailSender email, EmailTemplates templates, Clock clock, DazeProperties daze,
            AdminProperties admin) {
        this.jdbc = jdbc;
        this.email = email;
        this.templates = templates;
        this.clock = clock;
        this.daze = daze;
        this.admin = admin;
    }

    /** {@code admin-invite} with the console's invite link, after commit. */
    public void invite(String to, String rawToken) {
        afterCommit(() -> sendInvite(to, rawToken));
    }

    /** Sends the invite now; false (logged without the address) when the send fails. */
    boolean sendInvite(String to, String rawToken) {
        try {
            email.send(templates.adminInvite(to, consoleLink("invite", rawToken)));
            return true;
        } catch (RuntimeException e) {
            log.warn("admin invite not sent: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    /** {@code admin-enrol} to that admin with the console's setup link, after commit. */
    public void enrol(UUID userId, String rawToken) {
        afterCommit(() -> {
            try {
                jdbc.sql("select email, full_name from users where id = :id")
                        .param("id", userId)
                        .query((rs, i) -> templates.adminEnrol(rs.getString("email"), firstName(rs.getString("full_name")),
                                consoleLink("setup", rawToken)))
                        .optional()
                        .ifPresent(email::send);
            } catch (RuntimeException e) {
                log.warn("admin setup email not sent: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** {@code {frontendUrl}/{adminPath}/{page}/{token}}. */
    private String consoleLink(String page, String rawToken) {
        String base = daze.frontendUrl().strip();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/" + admin.path() + "/" + page + "/" + rawToken;
    }

    /** {@code admin-security-alert} to that admin. */
    public void securityAlert(UUID userId, String reason) {
        java.time.Instant at = clock.instant();
        afterCommit(() -> {
            try {
                jdbc.sql("select email, full_name from users where id = :id")
                        .param("id", userId)
                        .query((rs, i) -> templates.adminSecurityAlert(rs.getString("email"), firstName(rs.getString("full_name")), reason, at))
                        .optional()
                        .ifPresent(email::send);
            } catch (RuntimeException e) {
                log.warn("admin security alert not sent: {}", e.getClass().getSimpleName());
            }
        });
    }

    static void afterCommit(Runnable work) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    work.run();
                }
            });
        } else {
            work.run();
        }
    }

    private static String firstName(String full) {
        String s = full == null ? "" : full.strip();
        int space = s.indexOf(' ');
        return s.isEmpty() ? "there" : (space < 0 ? s : s.substring(0, space)).toLowerCase(java.util.Locale.ROOT);
    }
}
