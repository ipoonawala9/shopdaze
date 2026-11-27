package com.daze.email;

/** Sends transactional email. Swapping providers (Gmail SMTP now, Brevo later) is a config change. */
public interface EmailSender {
    void send(EmailMessage message);
}
