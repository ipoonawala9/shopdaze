package com.daze.shipping;

import com.daze.catalog.PriceRules;
import com.daze.common.NotFoundException;
import com.daze.shipping.dto.DeliveryCheck;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ShippingCheckController {

    private record Item(long pricePaise, int weightGrams) {}

    private final ShippingQuoter quoter;
    private final JdbcClient jdbc;

    ShippingCheckController(ShippingQuoter quoter, JdbcClient jdbc) {
        this.quoter = quoter;
        this.jdbc = jdbc;
    }

    @GetMapping("/api/shipping/check")
    DeliveryCheck check(@RequestParam(required = false) String pincode, @RequestParam(required = false) String slug) {
        Pincodes.require(pincode);
        Item item = new Item(0, 400);
        if (slug != null && !slug.isBlank()) {
            item = jdbc.sql("select " + PriceRules.PRICE + " as price_paise, p.weight_grams from products p" + PriceRules.JOIN
                            + "where p.slug = :slug and p.status = 'ACTIVE'")
                    .param("slug", slug)
                    .query((rs, i) -> new Item(rs.getLong("price_paise"), rs.getInt("weight_grams")))
                    .optional().orElseThrow(NotFoundException::new);
        }
        try {
            return new DeliveryCheck(pincode, true, quoter.options(pincode, item.pricePaise(), item.weightGrams()));
        } catch (UndeliverableException e) {
            return new DeliveryCheck(pincode, false, List.of());
        }
    }
}
