package com.daze.shipment;

/** A shipment as the shop sees it. {@code failureReason} is set only for FAILED. */
public record ShipmentView(String orderNumber, String status, String waybill, String failureReason) {}
