package com.daze.shipping;

import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Delhivery's live rates (Surface = standard, Express = express) with the shop's markup and free-shipping
 * rule. Refuses pincodes Delhivery can't serve. Falls back to flat fees whenever Delhivery isn't connected,
 * fails, or doesn't answer within {@link #DEFAULT_DEADLINE} — and keeps using them for a minute after an
 * outage — so a struggling carrier never stalls or blocks a sale.
 */
@Primary
@Component
public class DelhiveryShippingQuoter implements ShippingQuoter {

    static final Duration DEFAULT_DEADLINE = Duration.ofSeconds(4);
    private static final Duration COOL_OFF = Duration.ofSeconds(60);
    private static final Logger log = LoggerFactory.getLogger(DelhiveryShippingQuoter.class);
    private static final int SLAB_GRAMS = 500;

    private final DelhiveryClient client;
    private final DelhiveryProperties props;
    private final SettingsService settings;
    private final FlatRateShippingQuoter flat;
    private final Cache pins;
    private final Cache rates;
    private final Clock clock;
    private final Duration deadline;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile Instant downUntil = Instant.MIN;

    @Autowired
    public DelhiveryShippingQuoter(DelhiveryClient client, DelhiveryProperties props, SettingsService settings,
            FlatRateShippingQuoter flat, CacheManager caches, Clock clock) {
        this(client, props, settings, flat, caches, clock, DEFAULT_DEADLINE);
    }

    public DelhiveryShippingQuoter(DelhiveryClient client, DelhiveryProperties props, SettingsService settings,
            FlatRateShippingQuoter flat, CacheManager caches, Clock clock, Duration deadline) {
        this.client = client;
        this.props = props;
        this.settings = settings;
        this.flat = flat;
        this.pins = caches.getCache("delhivery-pins");
        this.rates = caches.getCache("delhivery-rates");
        this.clock = clock;
        this.deadline = deadline;
    }

    @Override
    public List<ShippingOption> options(String pincode, long subtotalPaise, int weightGrams) {
        Pincodes.require(pincode);
        ShippingSettings s = settings.shipping();
        if (!props.configured() || s.originPincode() == null || s.originPincode().isBlank() || clock.instant().isBefore(downUntil)) {
            return flat.options(pincode, subtotalPaise, weightGrams);
        }
        int slab = Math.max(1, (weightGrams + SLAB_GRAMS - 1) / SLAB_GRAMS) * SLAB_GRAMS;
        long started = System.nanoTime();
        // Express doesn't depend on serviceability, so it's fetched alongside to keep within the deadline.
        CompletableFuture<Long> express = CompletableFuture.supplyAsync(
                () -> rate(ShippingMethod.EXPRESS, s.originPincode(), pincode, slab), executor);
        long standardBase;
        try {
            standardBase = CompletableFuture.supplyAsync(() -> {
                Optional<DelhiveryClient.Serviceability> service = cached(pins, pincode, () -> client.serviceability(pincode));
                if (service.isEmpty() || !service.get().prepaid() || service.get().embargoed()) {
                    throw new UndeliverableException(pincode);
                }
                return rate(ShippingMethod.STANDARD, s.originPincode(), pincode, slab);
            }, executor).get(deadline.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            express.cancel(true);
            return outage(pincode, subtotalPaise, weightGrams, "slow");
        } catch (ExecutionException e) {
            express.cancel(true);
            if (e.getCause() instanceof UndeliverableException u) {
                throw u;
            }
            if (e.getCause() instanceof ShippingUnavailableException) {
                return outage(pincode, subtotalPaise, weightGrams, "unavailable");
            }
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            express.cancel(true);
            return flat.options(pincode, subtotalPaise, weightGrams);
        }
        if (standardBase <= 0) {
            // A nonsense rate (no rate card for this zone?) must not mean free delivery.
            express.cancel(true);
            log.warn("delhivery returned no standard rate, using flat fees");
            return flat.options(pincode, subtotalPaise, weightGrams);
        }
        List<ShippingOption> out = new ArrayList<>();
        out.add(FlatRateShippingQuoter.standard(FeeRules.apply(ShippingMethod.STANDARD, standardBase, subtotalPaise, s)));
        long remainingMs = Math.max(0, deadline.toMillis() - (System.nanoTime() - started) / 1_000_000);
        try {
            long expressBase = express.get(remainingMs, TimeUnit.MILLISECONDS);
            if (expressBase > 0) {
                out.add(FlatRateShippingQuoter.express(FeeRules.apply(ShippingMethod.EXPRESS, expressBase, subtotalPaise, s)));
            }
        } catch (TimeoutException | ExecutionException e) {
            express.cancel(true);
            log.warn("delhivery express rate unavailable, offering standard only");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return out;
    }

    private List<ShippingOption> outage(String pincode, long subtotalPaise, int weightGrams, String why) {
        downUntil = clock.instant().plus(COOL_OFF);
        log.warn("delhivery live rates {}, using flat fees for the next {}s", why, COOL_OFF.toSeconds());
        return flat.options(pincode, subtotalPaise, weightGrams);
    }

    /** The live rate; only positive rates are cached, so a bad answer isn't remembered for hours. */
    private long rate(ShippingMethod method, String origin, String dest, int slab) {
        String key = method + "|" + origin + "|" + dest + "|" + slab;
        Long cached = rates.get(key, Long.class);
        if (cached != null) {
            return cached;
        }
        long value = client.chargesPaise(method, origin, dest, slab);
        if (value > 0) {
            rates.put(key, value);
        }
        return value;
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
