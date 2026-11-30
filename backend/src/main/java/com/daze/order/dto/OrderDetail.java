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
        boolean receiptAvailable, boolean canRetryPayment, String paymentReference, Tracking tracking) {

    public record Item(String slug, String name, String size, String image, int qty, long unitPrice, long lineTotal) {}

    public record Address(String name, String phone, String line1, String line2, String city, String state, String pincode) {}
}
