package com.daze.email;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default sender for local development and tests: nothing leaves the server. Logs only the
 * subject and recipient domain (never the address or links) and keeps the last 50 in memory.
 */
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);
    private static final int KEEP = 50;
    private final Deque<EmailMessage> recent = new ArrayDeque<>();
    private int sentInTransaction;

    @Override
    public synchronized void send(EmailMessage message) {
        String domain = message.to().substring(message.to().indexOf('@') + 1);
        log.info("email (not sent, log provider): subject='{}' to-domain={}", message.subject(), domain);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            sentInTransaction++;
        }
        recent.addFirst(message);
        while (recent.size() > KEEP) {
            recent.removeLast();
        }
    }

    /** How many kept messages went to this address with a subject containing the fragment. */
    public synchronized long count(String to, String subjectFragment) {
        return recent.stream().filter(m -> m.to().equalsIgnoreCase(to) && m.subject().contains(subjectFragment)).count();
    }

    /** How many messages were sent while a database transaction was open (should stay 0). */
    public synchronized int sentInTransaction() {
        return sentInTransaction;
    }

    public synchronized Optional<EmailMessage> latestTo(String to) {
        for (Iterator<EmailMessage> it = recent.iterator(); it.hasNext(); ) {
            EmailMessage m = it.next();
            if (m.to().equalsIgnoreCase(to)) {
                return Optional.of(m);
            }
        }
        return Optional.empty();
    }
}
