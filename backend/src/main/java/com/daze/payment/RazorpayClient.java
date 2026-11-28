package com.daze.payment;

import java.util.Map;

/** The two Razorpay calls the shop needs. Never call these inside a database transaction. */
public interface RazorpayClient {

    record RazorpayOrderRef(String id, long amountPaise) {}

    record RazorpayRefundRef(String id) {}

    RazorpayOrderRef createOrder(long amountPaise, String receipt, Map<String, String> notes);

    RazorpayRefundRef refund(String paymentId, long amountPaise, String reason);
}
