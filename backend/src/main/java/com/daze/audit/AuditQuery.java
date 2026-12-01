package com.daze.audit;

import com.daze.audit.dto.AuditEntry;
import com.daze.audit.dto.AuditFilter;
import com.daze.common.PageResult;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AuditQuery {

    public static final int PAGE_SIZE = 50;

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public AuditQuery(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public PageResult<AuditEntry> search(AuditFilter f, int page) {
        int p = Math.max(page, 0);
        String where = """
                where (cast(:actor as uuid) is null or a.admin_user_id = cast(:actor as uuid))
                  and (cast(:action as text) is null or a.action = cast(:action as text))
                  and (cast(:entity as text) is null or a.entity = cast(:entity as text))
                  and (cast(:entityId as text) is null or a.entity_id = cast(:entityId as text))
                  and (cast(:from as timestamptz) is null or a.created_at >= cast(:from as timestamptz))
                  and (cast(:to as timestamptz) is null or a.created_at < cast(:to as timestamptz))
                """;
        UUID actor = f.actorId();
        Timestamp from = f.from() == null ? null : Timestamp.from(f.from());
        Timestamp to = f.to() == null ? null : Timestamp.from(f.to());
        long total = jdbc.sql("select count(*) from audit_log a " + where)
                .param("actor", actor).param("action", f.action()).param("entity", f.entity())
                .param("entityId", f.entityId()).param("from", from).param("to", to)
                .query(Long.class).single();
        var items = jdbc.sql("""
                select a.id, a.created_at, a.admin_user_id, u.email, a.action, a.entity, a.entity_id,
                       a.before::text as before, a.after::text as after, a.ip
                from audit_log a left join users u on u.id = a.admin_user_id
                """ + where + " order by a.created_at desc, a.id desc limit :limit offset :offset")
                .param("actor", actor).param("action", f.action()).param("entity", f.entity())
                .param("entityId", f.entityId()).param("from", from).param("to", to)
                .param("limit", PAGE_SIZE).param("offset", (long) p * PAGE_SIZE)
                .query((rs, n) -> new AuditEntry(
                        rs.getLong("id"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getObject("admin_user_id", UUID.class),
                        rs.getString("email"),
                        rs.getString("action"),
                        rs.getString("entity"),
                        rs.getString("entity_id"),
                        parse(rs.getString("before")),
                        parse(rs.getString("after")),
                        rs.getString("ip")))
                .list();
        return new PageResult<>(items, p, PAGE_SIZE, total);
    }

    private tools.jackson.databind.JsonNode parse(String s) {
        return s == null ? null : json.readTree(s);
    }
}
