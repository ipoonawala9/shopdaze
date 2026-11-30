package com.daze.shipment;

/** Where a parcel is. Rank orders the happy path; tracking only ever moves a shipment up the ranks. */
public enum ShipmentStatus {
    CREATING(0), FAILED(0), MANIFESTED(1), IN_TRANSIT(2), OUT_FOR_DELIVERY(3), DELIVERED(4), RTO(9), LOST(9), CANCELLED(9);

    private final int rank;

    ShipmentStatus(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    /** Delivered, returned, lost or cancelled: nothing changes it again. */
    public boolean terminal() {
        return rank >= 4;
    }

    /** With Delhivery and worth polling. */
    public boolean active() {
        return this == MANIFESTED || this == IN_TRANSIT || this == OUT_FOR_DELIVERY;
    }
}
