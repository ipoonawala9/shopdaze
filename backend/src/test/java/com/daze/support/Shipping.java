package com.daze.support;

import com.daze.shipping.DelhiveryClient.TrackingEvent;
import com.daze.shipping.DelhiveryClient.TrackingSnapshot;
import java.time.Instant;
import java.util.List;

/** Tracking snapshots shaped like Delhivery's, for tests. */
public final class Shipping {

    private Shipping() {}

    public static TrackingSnapshot snap(String waybill, String type, String status, Instant at) {
        return new TrackingSnapshot(waybill, type, status, at, "Mumbai_Hub (Maharashtra)",
                List.of(new TrackingEvent(at, status, "Mumbai_Hub (Maharashtra)", status + " scan")));
    }

    public static TrackingSnapshot inTransit(String waybill, Instant at) {
        return snap(waybill, "UD", "In Transit", at);
    }

    public static TrackingSnapshot outForDelivery(String waybill, Instant at) {
        return snap(waybill, "UD", "Dispatched", at);
    }

    public static TrackingSnapshot delivered(String waybill, Instant at) {
        return snap(waybill, "DL", "Delivered", at);
    }
}
