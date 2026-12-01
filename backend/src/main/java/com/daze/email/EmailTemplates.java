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

    /** {@code reason} e.g. "new sign-in from Mozilla/5.0 …" or "a recovery code was used to sign in". */
    public EmailMessage adminSecurityAlert(String to, String name, String reason, java.time.Instant at) {
        String when = formatIst(at);
        return render(to, "security alert: your dazé admin account", "admin-security-alert",
                Map.of("name", name, "reason", reason, "at", when),
                "hi " + name + ",\n\nwe noticed this on your dazé admin account at " + when + " (india time):\n" + reason
                        + "\n\nif this was you, there's nothing to do. if it wasn't, ask another admin to reset your 2-step"
                        + " verification and change your password straight away, or email hey.shopdaze@gmail.com.");
    }

    /** An invitation to become a dazé admin; {@code link} opens the console's invite page. */
    public EmailMessage adminInvite(String to, String link) {
        return render(to, "you're invited to the dazé admin", "admin-invite", Map.of("link", link),
                "hi,\n\nyou've been invited to help run dazé. set your password and 2-step verification here:\n" + link
                        + "\n\nthis link works once and expires in 72 hours. if you weren't expecting this, ignore this email.");
    }

    /** After another admin reset their 2-step verification; {@code link} opens the console's setup page. */
    public EmailMessage adminEnrol(String to, String name, String link) {
        return render(to, "set up 2-step verification for your dazé admin account", "admin-enrol",
                Map.of("name", name, "link", link),
                "hi " + name + ",\n\nanother admin reset the 2-step verification on your dazé admin account. set it up again"
                        + " here (you'll need your current password):\n" + link
                        + "\n\nthis link works once and expires in 72 hours. if you didn't expect this, email hey.shopdaze@gmail.com.");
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

    public EmailMessage orderPartiallyRefunded(OrderEmailData d, long amountPaise, String reason) {
        Map<String, Object> v = new java.util.HashMap<>(vars(d));
        v.put("reason", reason);
        v.put("amount", Money.format(amountPaise));
        String text = "hi " + d.firstName() + ",\n\nwe've refunded " + Money.format(amountPaise) + " of your order " + d.orderNumber()
                + " (" + reason + "). the rest of your order is unchanged. banks usually take 5–7 business days to show it.\n\n"
                + "view your order: " + d.orderUrl() + "\n\nquestions? hey.shopdaze@gmail.com";
        return render(d.to(), "we've refunded part of your dazé order " + d.orderNumber(), "order-partial-refund", v, text);
    }

    public EmailMessage orderShipped(OrderEmailData d, String waybill) {
        Map<String, Object> v = new java.util.HashMap<>(vars(d));
        v.put("waybill", waybill);
        String text = "hi " + d.firstName() + ",\n\nyour order " + d.orderNumber() + " is on its way. delhivery tracking number: "
                + waybill + "\n\nfollow it here: " + d.orderUrl();
        return render(d.to(), "your dazé order " + d.orderNumber() + " is on its way ✿", "order-shipped", v, text);
    }

    /** {@code exchangeDeadline} null = no exchange offer (replacement orders). */
    public EmailMessage orderDelivered(OrderEmailData d, java.time.Instant exchangeDeadline) {
        Map<String, Object> v = new java.util.HashMap<>(vars(d));
        String deadline = exchangeDeadline == null ? null : formatIst(exchangeDeadline);
        v.put("deadline", deadline);
        String text = "hi " + d.firstName() + ",\n\nyour order " + d.orderNumber() + " has arrived. we hope you love it."
                + (deadline == null ? "" : "\n\nwrong size? you can request a size exchange from your order page until " + deadline + ".")
                + "\n\n" + d.orderUrl();
        return render(d.to(), "your dazé order " + d.orderNumber() + " has arrived ✿", "order-delivered", v, text);
    }

    /** e.g. "3 dec, 6:40 pm" in India time. */
    public static String formatIst(java.time.Instant at) {
        return java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a", java.util.Locale.ENGLISH)
                .withZone(java.time.ZoneId.of("Asia/Kolkata")).format(at).toLowerCase(java.util.Locale.ROOT);
    }

    public EmailMessage exchangeOps(String to, ExchangeEmailData d) {
        String text = "new exchange request for " + d.orderNumber() + ": " + d.productName() + " " + d.fromSize() + " → " + d.toSize()
                + " (qty " + d.qty() + ")\ncustomer: " + d.customerEmail() + "\nreason: " + d.reason()
                + (d.photoUrls().isEmpty() ? "" : "\nphotos:\n" + String.join("\n", d.photoUrls()));
        return render(to, "exchange request " + d.orderNumber() + ": " + d.productName() + " " + d.fromSize() + " → " + d.toSize(),
                "exchange-ops", exchangeVars(d), text);
    }

    public EmailMessage exchangeReceived(ExchangeEmailData d) {
        String text = "hi " + d.firstName() + ",\n\nwe've got your request to exchange " + d.productName() + " (size " + d.fromSize()
                + " → " + d.toSize() + ") from order " + d.orderNumber() + ". we'll review it shortly and email you.";
        return render(d.customerEmail(), "we've got your exchange request ✿", "exchange-received", exchangeVars(d), text);
    }

    public EmailMessage exchangeApproved(ExchangeEmailData d) {
        String text = "hi " + d.firstName() + ",\n\nyour exchange for order " + d.orderNumber() + " is approved: " + d.productName()
                + " size " + d.fromSize() + " → " + d.toSize() + ".\n\nplease send the item back to:\n"
                + (d.returnAddress() == null ? "reply to this email and we'll send you the return address." : d.returnAddress())
                + "\n\nthe item needs to be unworn, unwashed and with all original tags attached. you arrange and pay for the return shipping.";
        return render(d.customerEmail(), "your exchange is approved ✿", "exchange-approved", exchangeVars(d), text);
    }

    public EmailMessage exchangeRejected(ExchangeEmailData d) {
        String text = "hi " + d.firstName() + ",\n\nwe can't approve your exchange request for order " + d.orderNumber() + ": "
                + d.note() + "\n\nquestions? reply to this email or write to hey.shopdaze@gmail.com.";
        return render(d.customerEmail(), "about your exchange request for " + d.orderNumber(), "exchange-rejected", exchangeVars(d), text);
    }

    private static Map<String, Object> exchangeVars(ExchangeEmailData d) {
        Map<String, Object> v = new java.util.HashMap<>();
        v.put("name", d.firstName());
        v.put("number", d.orderNumber());
        v.put("product", d.productName());
        v.put("fromSize", d.fromSize());
        v.put("toSize", d.toSize());
        v.put("qty", d.qty());
        v.put("reason", d.reason());
        v.put("note", d.note());
        v.put("returnAddress", d.returnAddress());
        v.put("customerEmail", d.customerEmail());
        v.put("link", d.orderUrl());
        v.put("photos", d.photoUrls());
        return v;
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
