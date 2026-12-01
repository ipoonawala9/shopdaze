package com.daze.admin.exchanges;

import com.daze.admin.exchanges.dto.AdminExchangeRow;
import com.daze.common.BadRequestException;
import com.daze.common.NotFoundException;
import com.daze.common.PageResult;
import com.daze.exchange.ExchangeStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The exchange queue, with each request's real photo URLs (in the order the customer added them). */
@Component
class AdminExchangeQuery {

    static final int PAGE_SIZE = 25;

    private static final String ROW = """
            select r.id, o.number, case when u.deleted_at is not null then 'deleted account' else u.full_name end as customer_name,
                   i.product_name, i.size, r.requested_size, r.qty, r.reason, r.status, r.created_at, rep.number as replacement_number,
                   array(select e.v ->> 'url' from jsonb_array_elements(r.photos) with ordinality as e(v, n) order by e.n) as photo_urls
            from exchange_requests r
              join orders o on o.id = r.order_id
              join order_items i on i.id = r.order_item_id
              join users u on u.id = r.user_id
              left join orders rep on rep.id = r.replacement_order_id""";

    private final JdbcClient jdbc;

    AdminExchangeQuery(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    PageResult<AdminExchangeRow> list(String status, int page) {
        int p = Math.max(page, 0);
        String st = status == null || status.isBlank() ? ExchangeStatus.REQUESTED.name() : status.strip();
        boolean all = "ALL".equals(st);
        if (!all && Arrays.stream(ExchangeStatus.values()).noneMatch(s -> s.name().equals(st))) {
            throw new BadRequestException("unknown exchange status");
        }
        String where = all ? "" : " where r.status = :status";
        // the ones waiting on a decision go oldest first; the rest newest first
        String order = ExchangeStatus.REQUESTED.name().equals(st) ? " order by r.created_at, r.id" : " order by r.created_at desc, r.id";
        var count = jdbc.sql("select count(*) from exchange_requests r" + where);
        var rows = jdbc.sql(ROW + where + order + " limit :limit offset :offset").param("limit", PAGE_SIZE).param("offset", (long) p * PAGE_SIZE);
        if (!all) {
            count = count.param("status", st);
            rows = rows.param("status", st);
        }
        List<AdminExchangeRow> items = rows.query(AdminExchangeQuery::row).list();
        return new PageResult<>(items, p, PAGE_SIZE, count.query(Long.class).single());
    }

    AdminExchangeRow get(UUID id) {
        return jdbc.sql(ROW + " where r.id = :id").param("id", id).query(AdminExchangeQuery::row).optional().orElseThrow(NotFoundException::new);
    }

    private static AdminExchangeRow row(ResultSet rs, int i) throws SQLException {
        java.sql.Array photos = rs.getArray("photo_urls");
        return new AdminExchangeRow(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("customer_name"), rs.getString("product_name"),
                rs.getString("size"), rs.getString("requested_size"), rs.getInt("qty"), rs.getString("reason"),
                photos == null ? List.of() : List.of((String[]) photos.getArray()), rs.getString("status"),
                rs.getTimestamp("created_at").toInstant(), rs.getString("replacement_number"));
    }
}
