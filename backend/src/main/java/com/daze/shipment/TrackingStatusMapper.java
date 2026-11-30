package com.daze.shipment;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Delhivery's StatusType / Status pair → our shipment status. Unknown pairs map to nothing (status kept). */
public final class TrackingStatusMapper {

    private static final Set<String> NOT_PICKED_UP = Set.of("manifested", "not picked", "open");

    private TrackingStatusMapper() {}

    public static Optional<ShipmentStatus> map(String statusType, String status) {
        String type = statusType == null ? "" : statusType.strip().toUpperCase(Locale.ROOT);
        String s = status == null ? "" : status.strip().toLowerCase(Locale.ROOT);
        if (s.startsWith("rto") || type.equals("RT")) return Optional.of(ShipmentStatus.RTO);
        if (type.equals("CN") || s.contains("cancel")) return Optional.of(ShipmentStatus.CANCELLED);
        if (s.equals("lost")) return Optional.of(ShipmentStatus.LOST);
        if (type.equals("DL")) return Optional.of(ShipmentStatus.DELIVERED);
        if (type.equals("UD")) {
            if (s.equals("dispatched")) return Optional.of(ShipmentStatus.OUT_FOR_DELIVERY);
            if (NOT_PICKED_UP.contains(s)) return Optional.of(ShipmentStatus.MANIFESTED);
            return Optional.of(ShipmentStatus.IN_TRANSIT);
        }
        return Optional.empty();
    }
}
