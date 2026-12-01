package com.daze.email;

/** Everything an exchange email shows. {@code note} is the shop's reason (rejections); {@code returnAddress} may be null; {@code photoUrls} are the customer's photos. */
public record ExchangeEmailData(String customerEmail, String firstName, String orderNumber, String productName, String fromSize,
        String toSize, int qty, String reason, String note, String returnAddress, String orderUrl,
        java.util.List<String> photoUrls) {}
