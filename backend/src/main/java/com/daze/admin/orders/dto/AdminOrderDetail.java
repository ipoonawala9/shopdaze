package com.daze.admin.orders.dto;

import com.daze.exchange.ExchangeView;
import com.daze.shipment.ShipmentView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One order with everything the admin needs. {@code shipment} is the live shipment, else the latest one (a FAILED or CANCELLED one, so
 * its reason shows), or null. {@code refundablePaise} is what a manual refund can still return (0 when there is no payment
 * to refund). {@code exchangeOf} is the original order's number for a replacement; {@code replacementNumbers} the
 * replacements made from this order.
 */
public record AdminOrderDetail(String number, String status, String label, String kind, Instant createdAt, Instant paidAt,
        UUID customerId, String customerName, String email, Address shipTo, String shippingMethod, String packagingName,
        long subtotalPaise, long discountPaise, long shippingPaise, long taxPaise, long totalPaise, List<Item> items,
        List<PaymentView> payments, List<RefundView> refunds, long refundablePaise, ShipmentView shipment, List<ExchangeView> exchanges,
        List<NoteView> notes, String exchangeOf, List<String> replacementNumbers) {

    public record Address(String name, String phone, String line1, String line2, String city, String state, String pincode) {}

    public record Item(UUID id, String slug, String name, String size, String image, int qty, long unitPricePaise, long lineTotalPaise) {}
}
