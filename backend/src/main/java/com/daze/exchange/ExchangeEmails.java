package com.daze.exchange;

import com.daze.config.DazeProperties;
import com.daze.email.EmailSender;
import com.daze.email.EmailTemplates;
import com.daze.email.ExchangeEmailData;
import com.daze.settings.SettingsService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/** Exchange emails. Call only after the transaction that changed the request commits; failures are logged, not thrown. */
@Component
class ExchangeEmails {

    private static final Logger log = LoggerFactory.getLogger(ExchangeEmails.class);

    private final JdbcClient jdbc;
    private final EmailSender email;
    private final EmailTemplates templates;
    private final DazeProperties props;
    private final SettingsService settings;

    ExchangeEmails(JdbcClient jdbc, EmailSender email, EmailTemplates templates, DazeProperties props, SettingsService settings) {
        this.jdbc = jdbc;
        this.email = email;
        this.templates = templates;
        this.props = props;
        this.settings = settings;
    }

    void requested(UUID requestId) {
        send(() -> {
            ExchangeEmailData d = load(requestId);
            email.send(templates.exchangeOps(props.email().ops(), d));
            email.send(templates.exchangeReceived(d));
        }, "exchange requested");
    }

    void approved(UUID requestId) {
        send(() -> email.send(templates.exchangeApproved(load(requestId))), "exchange approved");
    }

    void rejected(UUID requestId) {
        send(() -> email.send(templates.exchangeRejected(load(requestId))), "exchange rejected");
    }

    private ExchangeEmailData load(UUID requestId) {
        String returnAddress = settings.shipping().returnAddress();
        return jdbc.sql("""
                        select o.contact_email, u.full_name, o.number, i.product_name, i.size, r.requested_size, r.qty, r.reason, r.admin_note,
                               array(select e ->> 'url' from jsonb_array_elements(r.photos) e) as photo_urls
                        from exchange_requests r join orders o on o.id = r.order_id join order_items i on i.id = r.order_item_id
                        join users u on u.id = r.user_id where r.id = :id""")
                .param("id", requestId)
                .query((rs, i) -> {
                    String full = rs.getString("full_name").strip();
                    String first = (full.contains(" ") ? full.substring(0, full.indexOf(' ')) : full).toLowerCase(Locale.ROOT);
                    String number = rs.getString("number");
                    String url = UriComponentsBuilder.fromUriString(props.frontendUrl()).path("/orders/{n}").buildAndExpand(number).toUriString();
                    java.sql.Array photos = rs.getArray("photo_urls");
                    return new ExchangeEmailData(rs.getString("contact_email"), first, number, rs.getString("product_name"), rs.getString("size"),
                            rs.getString("requested_size"), rs.getInt("qty"), rs.getString("reason"), rs.getString("admin_note"),
                            returnAddress == null || returnAddress.isBlank() ? null : returnAddress, url,
                            photos == null ? List.of() : List.of((String[]) photos.getArray()));
                })
                .single();
    }

    private static void send(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException e) {
            log.error("could not send {} email: {}", what, e.getClass().getSimpleName());
        }
    }
}
