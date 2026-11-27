package com.daze.email;

import java.util.Map;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

/** Renders the brand's transactional emails from Thymeleaf templates in templates/email. */
@Component
public class EmailTemplates {

    private final TemplateEngine engine;

    public EmailTemplates(TemplateEngine engine) {
        this.engine = engine;
    }

    public EmailMessage verifyEmail(String to, String name, String link) {
        return render(to, "verify your email ✿", "verify-email", Map.of("name", name, "link", link),
                "hi " + name + ",\n\nconfirm your email for your dazé account:\n" + link
                        + "\n\nthis link expires in 24 hours. if you didn't sign up, you can ignore this email.");
    }

    public EmailMessage resetPassword(String to, String name, String link) {
        return render(to, "reset your dazé password", "reset-password", Map.of("name", name, "link", link),
                "hi " + name + ",\n\nreset your password here:\n" + link
                        + "\n\nthis link expires in 30 minutes. if you didn't ask for this, ignore this email — your password stays the same.");
    }

    public EmailMessage passwordChanged(String to, String name) {
        return render(to, "your dazé password was changed", "password-changed", Map.of("name", name),
                "hi " + name + ",\n\nyour password was just changed and all other devices were signed out."
                        + "\n\nif this wasn't you, reset your password straight away or email hey.shopdaze@gmail.com.");
    }

    private EmailMessage render(String to, String subject, String template, Map<String, Object> vars, String text) {
        Context ctx = new Context();
        ctx.setVariables(vars);
        String html = engine.process("email/" + template, ctx);
        return new EmailMessage(to, subject, html, text);
    }
}
