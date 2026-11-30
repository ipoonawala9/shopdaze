package com.daze.support;

import com.daze.shipping.DelhiveryClient;
import com.daze.shipping.ShippingMethod;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Records Delhivery calls instead of making them. Tests set answers and failures; {@link #reset()} in @BeforeEach. */
public class FakeDelhiveryClient implements DelhiveryClient {

    public volatile Optional<Serviceability> serviceability;
    public volatile RuntimeException serviceabilityFailure;
    public final Map<ShippingMethod, Long> charges = new ConcurrentHashMap<>();
    public final Map<ShippingMethod, RuntimeException> chargesFailure = new ConcurrentHashMap<>();
    public final AtomicReference<RuntimeException> createFailureOnce = new AtomicReference<>();
    public volatile long createDelayMs;
    public volatile long serviceabilityDelayMs;
    public final Map<ShippingMethod, Long> chargesDelayMs = new ConcurrentHashMap<>();
    public final Map<String, TrackingSnapshot> tracking = new ConcurrentHashMap<>();
    public volatile RuntimeException trackFailure;
    public volatile int trackFailuresRemaining;

    public final AtomicInteger serviceabilityCalls = new AtomicInteger();
    public final AtomicInteger chargesCalls = new AtomicInteger();
    public final AtomicInteger createCalls = new AtomicInteger();
    public final AtomicInteger trackCalls = new AtomicInteger();
    public final AtomicInteger callsInTransaction = new AtomicInteger();
    public final AtomicReference<ShipmentRequest> lastShipment = new AtomicReference<>();
    public final AtomicReference<Integer> lastChargesGrams = new AtomicReference<>();
    public final List<List<String>> trackedBatches = java.util.Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger seq = new AtomicInteger();

    public FakeDelhiveryClient() {
        reset();
    }

    public final void reset() {
        serviceability = Optional.of(new Serviceability(true, false));
        serviceabilityFailure = null;
        charges.clear();
        charges.put(ShippingMethod.STANDARD, 9000L);
        charges.put(ShippingMethod.EXPRESS, 18000L);
        chargesFailure.clear();
        createFailureOnce.set(null);
        createDelayMs = 0;
        serviceabilityDelayMs = 0;
        chargesDelayMs.clear();
        tracking.clear();
        trackFailure = null;
        trackFailuresRemaining = 0;
        serviceabilityCalls.set(0);
        chargesCalls.set(0);
        createCalls.set(0);
        trackCalls.set(0);
        callsInTransaction.set(0);
        lastShipment.set(null);
        lastChargesGrams.set(null);
        trackedBatches.clear();
    }

    private void note() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) callsInTransaction.incrementAndGet();
    }

    @Override
    public Optional<Serviceability> serviceability(String pincode) {
        note();
        serviceabilityCalls.incrementAndGet();
        sleep(serviceabilityDelayMs);
        if (serviceabilityFailure != null) throw serviceabilityFailure;
        return serviceability;
    }

    @Override
    public long chargesPaise(ShippingMethod method, String originPincode, String destPincode, int weightGrams) {
        note();
        chargesCalls.incrementAndGet();
        lastChargesGrams.set(weightGrams);
        sleep(chargesDelayMs.getOrDefault(method, 0L));
        RuntimeException failure = chargesFailure.get(method);
        if (failure != null) throw failure;
        return charges.getOrDefault(method, 0L);
    }

    @Override
    public String createShipment(ShipmentRequest req) {
        note();
        createCalls.incrementAndGet();
        sleep(createDelayMs);
        RuntimeException failure = createFailureOnce.getAndSet(null);
        if (failure != null) throw failure;
        lastShipment.set(req);
        return "WB" + String.format("%011d", seq.incrementAndGet() + System.nanoTime() % 1_000_000_000L);
    }

    @Override
    public byte[] label(String waybill) {
        note();
        return ("%PDF-1.4 label " + waybill).getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    }

    @Override
    public String requestPickup(String pickupLocation, LocalDate date, LocalTime time, int expectedCount) {
        note();
        return "PU-" + seq.incrementAndGet();
    }

    @Override
    public List<TrackingSnapshot> track(List<String> waybills) {
        note();
        trackCalls.incrementAndGet();
        trackedBatches.add(List.copyOf(waybills));
        if (trackFailure != null && trackFailuresRemaining > 0) {
            trackFailuresRemaining--;
            throw trackFailure;
        }
        return waybills.stream().map(tracking::get).filter(java.util.Objects::nonNull).toList();
    }

    private static void sleep(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
