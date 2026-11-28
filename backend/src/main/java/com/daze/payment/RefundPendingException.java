package com.daze.payment;

/** A refund is owed but Razorpay couldn't process it yet. The webhook answers 500 so Razorpay redelivers and we retry. */
public class RefundPendingException extends RuntimeException {

    public RefundPendingException(String orderNumber) {
        super("refund still pending for order " + orderNumber);
    }
}
