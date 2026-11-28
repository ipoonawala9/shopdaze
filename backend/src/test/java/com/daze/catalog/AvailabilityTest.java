package com.daze.catalog;

import static com.daze.support.Fixtures.*;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.daze.inventory.InventoryService;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class AvailabilityTest extends CatalogTestSupport {

    @Autowired InventoryService inventory;
    @Autowired TransactionTemplate tx;

    @Test
    void fullyReservedSizeShowsSoldOut() throws Exception {
        UUID cherryS = variant(jdbc, "cherry-berry-top", "S");
        UUID order = pendingOrder(jdbc, newUser(jdbc));
        tx.executeWithoutResult(s -> inventory.reserve(order, Map.of(cherryS, 10), java.time.Instant.now().plus(Duration.ofMinutes(15))));
        api("/api/products/cherry-berry-top").andExpect(jsonPath("$.sizes[?(@.size == 'S')].inStock").value(hasItem(false)));
        api("/api/products?sizes=S").andExpect(jsonPath("$.items[*].slug").value(not(hasItem("cherry-berry-top"))));
    }
}
