package com.daze.shipping;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

/**
 * Everything the shop asks Delhivery. Never call these inside a database transaction. Only
 * {@link HttpDelhiveryClient} knows Delhivery's field names.
 */
public interface DelhiveryClient {

    record Serviceability(boolean prepaid, boolean embargoed) {}

    record ShipmentRequest(String orderNumber, String name, String phone, String line1, String line2, String city, String state,
            String pincode, String productsDesc, long declaredValuePaise, int quantity, int weightGrams, int lengthCm, int breadthCm,
            int heightCm, ShippingMethod method, String pickupLocation, String sellerName) {}

    record TrackingEvent(Instant at, String status, String location, String detail) {}

    record TrackingSnapshot(String waybill, String statusType, String status, Instant statusAt, String location,
            List<TrackingEvent> scans) {}

    /** Empty when Delhivery doesn't list the pincode at all. */
    Optional<Serviceability> serviceability(String pincode);

    /** The live rate in paise, rounded up to whole rupees. */
    long chargesPaise(ShippingMethod method, String originPincode, String destPincode, int weightGrams);

    /** Registers the shipment and returns its waybill. */
    String createShipment(ShipmentRequest req);

    byte[] label(String waybill);

    /** Returns Delhivery's pickup request id. */
    String requestPickup(String pickupLocation, LocalDate date, LocalTime time, int expectedCount);

    /** At most 25 waybills per call. */
    List<TrackingSnapshot> track(List<String> waybills);
}
