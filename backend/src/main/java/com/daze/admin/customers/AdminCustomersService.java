package com.daze.admin.customers;

import com.daze.admin.customers.dto.AdminCustomerDetail;
import com.daze.admin.customers.dto.AdminCustomerProfile;
import com.daze.admin.customers.dto.AdminCustomerRow;
import com.daze.admin.orders.AdminOrderQuery;
import com.daze.audit.AuditService;
import com.daze.audit.AuditService.Actions;
import com.daze.common.BadRequestException;
import com.daze.common.LikeEscape;
import com.daze.common.NotFoundException;
import com.daze.common.PageResult;
import com.daze.common.TextSanitizer;
import com.daze.security.SessionInvalidator;
import com.daze.user.dto.AddressDto;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Customers for the admin: search, a record (every view audited), disable and enable. Admin accounts are never shown here. */
@Service
public class AdminCustomersService {

    public static final int PAGE_SIZE = 25;
    static final String DELETED = "deleted account";

    private static final String SELECT = """
            select u.id, case when u.deleted_at is not null then '%s' else u.full_name end as full_name, u.email, u.phone, u.status,
                   u.email_verified_at is not null as verified, u.created_at,
                   (select count(*) from orders o where o.user_id = u.id and o.status not in ('PENDING_PAYMENT', 'EXPIRED')) as order_count,
                   coalesce((select sum(o.total_paise) from orders o where o.user_id = u.id and o.kind = 'SALE' and o.status in ('PAID', 'REFUNDED')), 0)
                   - coalesce((select sum(r.amount_paise) from refunds r join orders o on o.id = r.order_id
                               where o.user_id = u.id and o.kind = 'SALE' and r.status = 'SUCCEEDED'), 0) as spent
            from users u""".formatted(DELETED);

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final SessionInvalidator sessions;
    private final AdminOrderQuery orders;

    public AdminCustomersService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, SessionInvalidator sessions, AdminOrderQuery orders) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.sessions = sessions;
        this.orders = orders;
    }

    public PageResult<AdminCustomerRow> search(String q, int page) {
        int p = Math.max(page, 0);
        String term = q == null ? "" : q.strip();
        String where = " where u.role = 'CUSTOMER'";
        if (!term.isEmpty()) {
            where += " and (u.full_name ilike :q escape '\\' or u.email ilike :q escape '\\')";
        }
        var count = jdbc.sql("select count(*) from users u" + where);
        var rows = jdbc.sql(SELECT + where + " order by u.created_at desc, u.id limit :limit offset :offset")
                .param("limit", PAGE_SIZE).param("offset", (long) p * PAGE_SIZE);
        if (!term.isEmpty()) {
            String pattern = LikeEscape.contains(term);
            count = count.param("q", pattern);
            rows = rows.param("q", pattern);
        }
        List<AdminCustomerRow> items = rows.query((rs, i) -> new AdminCustomerRow(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getString("email"), rs.getString("status"), rs.getBoolean("verified"), rs.getTimestamp("created_at").toInstant(),
                rs.getInt("order_count"), rs.getLong("spent"))).list();
        return new PageResult<>(items, p, PAGE_SIZE, count.query(Long.class).single());
    }

    /** The customer's record; viewing it is audited because it shows addresses and phone numbers. */
    public AdminCustomerDetail view(UUID actor, UUID id) {
        AdminCustomerProfile profile = profile(id);
        List<AddressDto> addresses = jdbc.sql("""
                        select id, name, phone, line1, line2, city, state, pincode, is_default from addresses
                        where user_id = :u order by is_default desc, created_at, id""")
                .param("u", id)
                .query((rs, i) -> new AddressDto(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"), rs.getString("line1"),
                        rs.getString("line2"), rs.getString("city"), rs.getString("state"), rs.getString("pincode"), rs.getBoolean("is_default")))
                .list();
        AdminCustomerDetail detail = new AdminCustomerDetail(profile, addresses, orders.forCustomer(id));
        audit.recordNow(actor, Actions.CUSTOMER_VIEWED, "user", id.toString(), null, null);
        return detail;
    }

    public AdminCustomerProfile disable(UUID actor, UUID id, String reason) {
        String clean = TextSanitizer.cleanRequired(reason, "reason", 200);
        if (clean.codePointCount(0, clean.length()) < 3) {
            throw new BadRequestException("reason must be 3–200 characters");
        }
        change(actor, id, "ACTIVE", "DISABLED", Actions.CUSTOMER_DISABLED, clean);
        sessions.invalidateAll(id);
        return profile(id);
    }

    public AdminCustomerProfile enable(UUID actor, UUID id) {
        change(actor, id, "DISABLED", "ACTIVE", Actions.CUSTOMER_ENABLED, null);
        return profile(id);
    }

    /** Moves a customer between ACTIVE and DISABLED; already there is a no-op. A deleted account stays disabled. */
    private void change(UUID actor, UUID id, String from, String to, String action, String reason) {
        tx.executeWithoutResult(status -> {
            var row = jdbc.sql("select status, deleted_at is not null as deleted from users where id = :id and role = 'CUSTOMER' for update")
                    .param("id", id).query((rs, i) -> Map.entry(rs.getString("status"), rs.getBoolean("deleted"))).optional()
                    .orElseThrow(NotFoundException::new);
            if (!from.equals(row.getKey()) || row.getValue()) {
                return;
            }
            jdbc.sql("update users set status = :to where id = :id").param("to", to).param("id", id).update();
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("status", to);
            if (reason != null) {
                after.put("reason", reason);
            }
            audit.record(actor, action, "user", id.toString(), Map.of("status", from), after);
        });
    }

    private AdminCustomerProfile profile(UUID id) {
        return jdbc.sql(SELECT + " where u.id = :id and u.role = 'CUSTOMER'").param("id", id)
                .query((rs, i) -> new AdminCustomerProfile(rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("email"),
                        rs.getString("phone"), rs.getString("status"), rs.getBoolean("verified"), rs.getTimestamp("created_at").toInstant(),
                        rs.getInt("order_count"), rs.getLong("spent")))
                .optional().orElseThrow(NotFoundException::new);
    }
}
