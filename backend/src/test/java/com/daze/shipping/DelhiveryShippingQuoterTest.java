package com.daze.shipping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import com.daze.support.FakeDelhiveryClient;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;

class DelhiveryShippingQuoterTest {

    private final FakeDelhiveryClient client = new FakeDelhiveryClient();
    private final com.daze.support.TestBeans.MutableClock clock = new com.daze.support.TestBeans.MutableClock();
    private java.time.Duration deadline = java.time.Duration.ofSeconds(4);
    private ShippingSettings settings = settings(0, null, "400001");

    static ShippingSettings settings(long markup, Long threshold, String origin) {
        return new ShippingSettings(9900, 19900, threshold, markup, origin, "Daze Studio", null, 30, 25, 5);
    }

    private DelhiveryShippingQuoter quoter(String token) {
        SettingsService s = new SettingsService(null, null) {
            @Override public ShippingSettings shipping() { return settings; }
        };
        CaffeineCacheManager caches = new CaffeineCacheManager();
        caches.registerCustomCache("delhivery-pins", Caffeine.newBuilder().build());
        caches.registerCustomCache("delhivery-rates", Caffeine.newBuilder().build());
        return new DelhiveryShippingQuoter(client, new DelhiveryProperties("https://x", token, ""), s, new FlatRateShippingQuoter(s), caches,
                clock, deadline);
    }

    private static List<Long> fees(List<ShippingOption> options) {
        return options.stream().map(ShippingOption::feePaise).toList();
    }

    @Test
    void liveRatesWithMarkup() {
        settings = settings(1000, null, "400001");
        client.charges.put(ShippingMethod.STANDARD, 10500L);
        client.charges.put(ShippingMethod.EXPRESS, 21000L);
        List<ShippingOption> options = quoter("tok").options("400050", 100000, 400);
        assertThat(fees(options)).containsExactly(11500L, 22000L);
        assertThat(options.get(0).estimate()).isEqualTo("7–15 business days");
        assertThat(options.get(1).label()).isEqualTo("express");
    }

    @Test
    void freeStandardAboveThresholdOnLiveRates() {
        settings = settings(0, 200000L, "400001");
        assertThat(fees(quoter("tok").options("400050", 254800, 800))).containsExactly(0L, 18000L);
    }

    @Test
    void slabRoundsUpTo500g() {
        quoter("tok").options("400050", 100, 820);
        assertThat(client.lastChargesGrams.get()).isEqualTo(1000);
    }

    @Test
    void ratesAreCached() {
        DelhiveryShippingQuoter q = quoter("tok");
        q.options("400050", 100, 400);
        q.options("400050", 100, 450);
        assertThat(client.chargesCalls.get()).isEqualTo(2);
        assertThat(client.serviceabilityCalls.get()).isEqualTo(1);
    }

    @Test
    void undeliverableThrows409() {
        client.serviceability = Optional.empty();
        assertThatThrownBy(() -> quoter("tok").options("400050", 100, 400))
                .isInstanceOf(UndeliverableException.class)
                .hasMessage("we can't deliver to 400050 yet — try another pincode");
        client.serviceability = Optional.of(new DelhiveryClient.Serviceability(true, true));
        assertThatThrownBy(() -> quoter("tok").options("400051", 100, 400)).isInstanceOf(UndeliverableException.class);
        client.serviceability = Optional.of(new DelhiveryClient.Serviceability(false, false));
        assertThatThrownBy(() -> quoter("tok").options("400052", 100, 400)).isInstanceOf(UndeliverableException.class);
    }

    @Test
    void delhiveryDownFallsBackToFlatRates() {
        client.serviceabilityFailure = new ShippingUnavailableException();
        assertThat(fees(quoter("tok").options("400050", 100, 400))).containsExactly(9900L, 19900L);
    }

    @Test
    void standardChargesFailureFallsBackToFlatRates() {
        client.chargesFailure.put(ShippingMethod.STANDARD, new ShippingUnavailableException());
        assertThat(fees(quoter("tok").options("400050", 100, 400))).containsExactly(9900L, 19900L);
    }

    @Test
    void expressFailureDropsExpressOnly() {
        client.chargesFailure.put(ShippingMethod.EXPRESS, new ShippingUnavailableException());
        List<ShippingOption> options = quoter("tok").options("400050", 100, 400);
        assertThat(options).extracting(ShippingOption::method).containsExactly(ShippingMethod.STANDARD);
        assertThat(fees(options)).containsExactly(9000L);
        client.reset();
        client.charges.put(ShippingMethod.EXPRESS, 0L);
        assertThat(quoter("tok").options("400050", 100, 400)).extracting(ShippingOption::method).containsExactly(ShippingMethod.STANDARD);
    }

    @Test
    void unconfiguredUsesFlatRates() {
        assertThat(fees(quoter("").options("400050", 100, 400))).containsExactly(9900L, 19900L);
        assertThat(client.serviceabilityCalls.get() + client.chargesCalls.get()).isZero();
    }

    @Test
    void noOriginPincodeUsesFlatRates() {
        settings = settings(0, null, null);
        assertThat(fees(quoter("tok").options("400050", 100, 400))).containsExactly(9900L, 19900L);
        assertThat(client.chargesCalls.get()).isZero();
    }

    @Test
    void slowDelhiveryFallsBackWithinDeadline() {
        deadline = java.time.Duration.ofMillis(300);
        client.serviceabilityDelayMs = 3000;
        long start = System.nanoTime();
        List<ShippingOption> options = quoter("tok").options("400050", 100, 400);
        long tookMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(fees(options)).containsExactly(9900L, 19900L);
        assertThat(tookMs).isLessThan(1500);
    }

    @Test
    void outageIsRememberedForAMinute() {
        client.serviceabilityFailure = new ShippingUnavailableException();
        DelhiveryShippingQuoter q = quoter("tok");
        q.options("400050", 100, 400);
        q.options("400051", 100, 400);
        assertThat(client.serviceabilityCalls.get()).isEqualTo(1);
        client.serviceabilityFailure = null;
        clock.advance(java.time.Duration.ofSeconds(61));
        assertThat(fees(q.options("400052", 100, 400))).containsExactly(9000L, 18000L);
    }

    @Test
    void slowExpressDropsExpressOnly() {
        deadline = java.time.Duration.ofMillis(400);
        client.chargesDelayMs.put(ShippingMethod.EXPRESS, 3000L);
        List<ShippingOption> options = quoter("tok").options("400050", 100, 400);
        assertThat(options).extracting(ShippingOption::method).containsExactly(ShippingMethod.STANDARD);
        assertThat(fees(options)).containsExactly(9000L);
    }

    @Test
    void zeroStandardRateFallsBackToFlatAndIsNotCached() {
        client.charges.put(ShippingMethod.STANDARD, 0L);
        DelhiveryShippingQuoter q = quoter("tok");
        assertThat(fees(q.options("400050", 100, 400))).containsExactly(9900L, 19900L);
        client.charges.put(ShippingMethod.STANDARD, 10500L);
        assertThat(fees(q.options("400050", 100, 400))).containsExactly(10500L, 18000L);
    }
}
