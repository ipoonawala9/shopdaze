package com.daze.order.dto;

import com.daze.shipment.dto.Tracking;
import java.time.Instant;
import java.util.List;

/**
 * One order as its owner sees it. {@code paymentReference} is the Razorpay payment id shown on the receipt;
 * {@code tracking} is null until Delhivery has the parcel.
 */
public record OrderDetail(String number, String status, String statusLabel, Instant createdAt, Instant paidAt, List<Item> items,
        long subtotal, long shipping, long total, String shippingMethod, String packagingName, Address shipTo,
        boolean receiptAvailable, boolean canRetryPayment, String paymentReference, Tracking tracking, String kind) {

    /** {@code id} identifies the line for exchange requests. */
    public record Item(java.util.UUID id, String slug, String name, String size, String image, int qty, long unitPrice, long lineTotal,
            ItemExchange exchange) {}

    /**
     * Exchange state for one line. {@code status}/{@code requestedSize}/{@code qty} describe the latest request
     * (null if none); {@code note} is the shop's reason, shown only for REJECTED.
     */
    public record ItemExchange(boolean eligible, Instant deadline, String status, String requestedSize, Integer qty, String note) {}

    public record Address(String name, String phone, String line1, String line2, String city, String state, String pincode) {}
}
