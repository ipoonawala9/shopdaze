package com.daze.email;

import com.daze.common.Money;
import java.util.List;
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

    public EmailMessage orderConfirmed(OrderEmailData d) {
        String text = "hi " + d.firstName() + ",\n\nyour order " + d.orderNumber() + " is confirmed. total: " + Money.format(d.total())
                + "\nwe'll pack it with \u201c" + d.packagingName() + "\u201d on it and ship within 7–15 business days.\n\n"
                + "view your order: " + d.orderUrl();
        return render(d.to(), "your dazé order " + d.orderNumber() + " is confirmed ✿", "order-confirmed", vars(d), text);
    }

    public EmailMessage orderRefunded(OrderEmailData d, String reason) {
        Map<String, Object> v = new java.util.HashMap<>(vars(d));
        v.put("reason", reason);
        String text = "hi " + d.firstName() + ",\n\nwe've refunded your order " + d.orderNumber() + " in full ("
                + Money.format(d.total()) + ") because " + reason + ". banks usually take 5–7 business days to show it.\n\n"
                + "questions? hey.shopdaze@gmail.com";
        return render(d.to(), "we've refunded your dazé order " + d.orderNumber(), "order-refunded", v, text);
    }

    private static Map<String, Object> vars(OrderEmailData d) {
        List<Map<String, Object>> lines = d.lines().stream()
                .map(l -> Map.<String, Object>of("name", l.name(), "size", l.size(), "qty", l.qty(), "total", Money.format(l.lineTotal())))
                .toList();
        return Map.of("name", d.firstName(), "number", d.orderNumber(), "packagingName", d.packagingName(), "lines", lines,
                "subtotal", Money.format(d.subtotal()), "shipping", Money.format(d.shipping()), "total", Money.format(d.total()),
                "address", d.addressBlock(), "link", d.orderUrl());
    }

    private EmailMessage render(String to, String subject, String template, Map<String, Object> vars, String text) {
        Context ctx = new Context();
        ctx.setVariables(vars);
        String html = engine.process("email/" + template, ctx);
        return new EmailMessage(to, subject, html, text);
    }
}
