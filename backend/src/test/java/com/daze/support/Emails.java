package com.daze.support;

import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads emails captured by {@link LoggingEmailSender} in tests. */
public final class Emails {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    private Emails() {}

    public static Optional<EmailMessage> latestTo(LoggingEmailSender sender, String to) {
        return sender.latestTo(to);
    }

    public static String tokenFrom(EmailMessage message) {
        Matcher m = TOKEN.matcher(message.html());
        if (!m.find()) {
            throw new AssertionError("no token link in email: " + message.subject());
        }
        return m.group(1);
    }
}
