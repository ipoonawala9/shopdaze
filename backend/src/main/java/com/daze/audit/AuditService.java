package com.daze.audit;

import com.daze.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Append-only audit trail. Rows are written in the caller's transaction so a rolled-back write leaves no trace.
 * Redaction drops map keys (at any depth) whose lower-case form contains password, secret, token, totp, hash or
 * recoverycode, or equals code. Ordinary fields such as hsnCode, postalCode and discountCode are kept.
 */
@Service
public class AuditService {

    private static final Set<String> SECRET_FRAGMENTS = Set.of("password", "secret", "token", "totp", "hash", "recoverycode");
    private static final int USER_AGENT_MAX = 300;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ClientIpResolver ips;

    public AuditService(JdbcClient jdbc, JsonMapper json, ClientIpResolver ips) {
        this.jdbc = jdbc;
        this.json = json;
        this.ips = ips;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, String action, String entity, String entityId, Object before, Object after) {
        insert(actorId, action, entity, entityId, before, after);
    }

    /** For events with no surrounding write (sign-ins): commits on its own. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordNow(UUID actorId, String action, String entity, String entityId, Object before, Object after) {
        insert(actorId, action, entity, entityId, before, after);
    }

    private void insert(UUID actorId, String action, String entity, String entityId, Object before, Object after) {
        String ip = null;
        String userAgent = null;
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            HttpServletRequest request = sra.getRequest();
            ip = ips.resolve(request);
            String ua = request.getHeader("User-Agent");
            userAgent = ua == null ? null : ua.substring(0, Math.min(ua.length(), USER_AGENT_MAX));
        }
        jdbc.sql("""
                insert into audit_log (admin_user_id, action, entity, entity_id, before, after, ip, user_agent)
                values (:actor, :action, :entity, :entityId, cast(:before as jsonb), cast(:after as jsonb), :ip, :ua)
                """)
                .param("actor", actorId)
                .param("action", action)
                .param("entity", entity)
                .param("entityId", entityId)
                .param("before", redacted(before))
                .param("after", redacted(after))
                .param("ip", ip)
                .param("ua", userAgent)
                .update();
    }

    private String redacted(Object value) {
        if (value == null) {
            return null;
        }
        JsonNode tree = value instanceof JsonNode n ? n.deepCopy() : json.valueToTree(value);
        return json.writeValueAsString(strip(tree));
    }

    private JsonNode strip(JsonNode node) {
        if (node instanceof ObjectNode obj) {
            Iterator<Map.Entry<String, JsonNode>> it = obj.properties().iterator();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                if (isSecret(e.getKey())) {
                    it.remove();
                } else {
                    strip(e.getValue());
                }
            }
        } else if (node instanceof ArrayNode arr) {
            arr.forEach(this::strip);
        }
        return node;
    }

    private static boolean isSecret(String key) {
        String k = key.toLowerCase(java.util.Locale.ROOT);
        return k.equals("code") || SECRET_FRAGMENTS.stream().anyMatch(k::contains);
    }

    public static final class Actions {
        private Actions() {}

        public static final String ADMIN_SIGNED_IN = "ADMIN_SIGNED_IN";
        public static final String ADMIN_SIGNED_IN_RECOVERY = "ADMIN_SIGNED_IN_RECOVERY";
        public static final String ADMIN_LOCKED = "ADMIN_LOCKED";
        public static final String ADMIN_INVITED = "ADMIN_INVITED";
        public static final String ADMIN_INVITE_REVOKED = "ADMIN_INVITE_REVOKED";
        public static final String ADMIN_INVITE_ACCEPTED = "ADMIN_INVITE_ACCEPTED";
        public static final String ADMIN_2FA_ENROLLED = "ADMIN_2FA_ENROLLED";
        public static final String ADMIN_2FA_RESET = "ADMIN_2FA_RESET";
        public static final String ADMIN_REVOKED = "ADMIN_REVOKED";
        public static final String RECOVERY_CODES_REGENERATED = "RECOVERY_CODES_REGENERATED";
        public static final String PRODUCT_CREATED = "PRODUCT_CREATED";
        public static final String PRODUCT_UPDATED = "PRODUCT_UPDATED";
        public static final String PRODUCT_STATUS_CHANGED = "PRODUCT_STATUS_CHANGED";
        public static final String STOCK_CHANGED = "STOCK_CHANGED";
        public static final String IMAGE_ADDED = "IMAGE_ADDED";
        public static final String IMAGE_UPDATED = "IMAGE_UPDATED";
        public static final String IMAGES_REORDERED = "IMAGES_REORDERED";
        public static final String IMAGE_REMOVED = "IMAGE_REMOVED";
        public static final String MODEL_RUN_REQUESTED = "MODEL_RUN_REQUESTED";
        public static final String PAIRINGS_UPDATED = "PAIRINGS_UPDATED";
        public static final String COLLECTION_SAVED = "COLLECTION_SAVED";
        public static final String COLLECTION_DELETED = "COLLECTION_DELETED";
        public static final String ORDER_VIEWED = "ORDER_VIEWED";
        public static final String LABEL_DOWNLOADED = "LABEL_DOWNLOADED";
        public static final String ORDER_NOTE_ADDED = "ORDER_NOTE_ADDED";
        public static final String REFUND_REQUESTED = "REFUND_REQUESTED";
        public static final String REFUND_SETTLED = "REFUND_SETTLED";
        public static final String SHIPMENT_CREATED = "SHIPMENT_CREATED";
        public static final String SHIPMENT_RECORDED = "SHIPMENT_RECORDED";
        public static final String SHIPMENT_CANCELLED = "SHIPMENT_CANCELLED";
        public static final String PICKUP_SCHEDULED = "PICKUP_SCHEDULED";
        public static final String EXCHANGE_APPROVED = "EXCHANGE_APPROVED";
        public static final String EXCHANGE_REJECTED = "EXCHANGE_REJECTED";
        public static final String EXCHANGE_RECEIVED = "EXCHANGE_RECEIVED";
        public static final String EXCHANGE_CANCELLED = "EXCHANGE_CANCELLED";
        public static final String CUSTOMER_VIEWED = "CUSTOMER_VIEWED";
        public static final String CUSTOMER_DISABLED = "CUSTOMER_DISABLED";
        public static final String CUSTOMER_ENABLED = "CUSTOMER_ENABLED";
        public static final String CONTENT_UPDATED = "CONTENT_UPDATED";
        public static final String HOME_UPDATED = "HOME_UPDATED";
        public static final String CATEGORY_UPDATED = "CATEGORY_UPDATED";
        public static final String SETTINGS_UPDATED = "SETTINGS_UPDATED";
    }
}
