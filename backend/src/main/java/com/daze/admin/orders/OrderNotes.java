package com.daze.admin.orders;

import com.daze.admin.orders.dto.NoteView;
import com.daze.audit.AuditService;
import com.daze.common.BadRequestException;
import com.daze.common.NotFoundException;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Admins' private notes on an order. Append-only; each one is audited in the same transaction. */
@Service
public class OrderNotes {

    private static final int MAX = 1000;
    /** Control and invisible formatting characters, except line breaks and ZWJ/ZWNJ (Indic scripts, emoji). */
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\n\\u200C\\u200D]]");

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final Clock clock;

    public OrderNotes(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.clock = clock;
    }

    public NoteView add(UUID actor, String number, String body) {
        String text = clean(body);
        Instant now = clock.instant();
        return tx.execute(status -> {
            UUID orderId = jdbc.sql("select id from orders where number = :n").param("n", number).query(UUID.class).optional()
                    .orElseThrow(NotFoundException::new);
            UUID id = jdbc.sql("insert into order_notes (order_id, author_id, body, created_at) values (:o, :a, :b, :now) returning id")
                    .param("o", orderId).param("a", actor).param("b", text).param("now", Timestamp.from(now)).query(UUID.class).single();
            audit.record(actor, AuditService.Actions.ORDER_NOTE_ADDED, "order", number, null, Map.of("noteId", id));
            String author = jdbc.sql("select full_name from users where id = :a").param("a", actor).query(String.class).single();
            return new NoteView(author, text, now);
        });
    }

    /** NFC, line breaks kept (\r\n → \n), other control/invisible characters removed, trimmed; 1–1000 characters. */
    static String clean(String raw) {
        String s = raw == null ? "" : Normalizer.normalize(raw, Normalizer.Form.NFC).replace("\r\n", "\n").replace('\r', '\n');
        s = INVISIBLE.matcher(s).replaceAll("").strip();
        int n = s.codePointCount(0, s.length());
        if (n < 1 || n > MAX) {
            throw new BadRequestException("a note must be 1–" + MAX + " characters");
        }
        return s;
    }
}
