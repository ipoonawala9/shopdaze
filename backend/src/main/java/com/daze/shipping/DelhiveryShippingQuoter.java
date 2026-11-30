package com.daze.shipping;

import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Delhivery's live rates (Surface = standard, Express = express) with the shop's markup and free-shipping
 * rule. Refuses pincodes Delhivery can't serve; falls back to flat fees whenever Delhivery isn't
 * connected or doesn't answer, so the carrier never blocks a sale.
 */
@Primary
@Component
public class DelhiveryShippingQuoter implements ShippingQuoter {

    private static final Logger log = LoggerFactory.getLogger(DelhiveryShippingQuoter.class);
    private static final int SLAB_GRAMS = 500;

    private final DelhiveryClient client;
    private final DelhiveryProperties props;
    private final SettingsService settings;
    private final FlatRateShippingQuoter flat;
    private final Cache pins;
    private final Cache rates;

    public DelhiveryShippingQuoter(DelhiveryClient client, DelhiveryProperties props, SettingsService settings,
            FlatRateShippingQuoter flat, CacheManager caches) {
        this.client = client;
        this.props = props;
        this.settings = settings;
        this.flat = flat;
        this.pins = caches.getCache("delhivery-pins");
        this.rates = caches.getCache("delhivery-rates");
    }

    @Override
    public List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams) {
        Pincodes.require(pincode);
        ShippingSettings s = settings.shipping();
        if (!props.configured() || s.originPincode() == null || s.originPincode().isBlank()) {
            return flat.options(pincode, subtotalPaise, weightGrams);
        }
        int slab = Math.max(1, (weightGrams + SLAB_GRAMS - 1) / SLAB_GRAMS) * SLAB_GRAMS;
        long standardBase;
        try {
            Optional<DelhiveryClient.Serviceability> service = cached(pins, pincode, () -> client.serviceability(pincode));
            if (service.isEmpty() || !service.get().prepaid() || service.get().embargoed()) {
                throw new UndeliverableException(pincode);
            }
            standardBase = rate(ShippingMethod.STANDARD, s.originPincode(), pincode, slab);
        } catch (ShippingUnavailableException e) {
            log.warn("delhivery live rates unavailable, using flat fees");
            return flat.options(pincode, subtotalPaise, weightGrams);
        }
        List<ShippingOption> out = new ArrayList<>();
        out.add(FlatRateShippingQuoter.standard(FeeRules.apply(ShippingMethod.STANDARD, standardBase, subtotalPaise, s)));
        try {
            long expressBase = rate(ShippingMethod.EXPRESS, s.originPincode(), pincode, slab);
            if (expressBase > 0) {
                out.add(FlatRateShippingQuoter.express(FeeRules.apply(ShippingMethod.EXPRESS, expressBase, subtotalPaise, s)));
            }
        } catch (ShippingUnavailableException e) {
            log.warn("delhivery express rate unavailable, offering standard only");
        }
        return out;
    }

    private long rate(ShippingMethod method, String origin, String dest, int slab) {
        String key = method + "|" + origin + "|" + dest + "|" + slab;
        return cached(rates, key, () -> client.chargesPaise(method, origin, dest, slab));
    }

    /** Cache.get(key, loader) wraps loader exceptions; unwrap so callers see the real one. */
    private static <T> T cached(Cache cache, String key, java.util.concurrent.Callable<T> loader) {
        try {
            return cache.get(key, loader);
        } catch (Cache.ValueRetrievalException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw e;
        }
    }
}
