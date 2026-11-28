package com.daze.settings;

/** Company details for receipts. GST stays off until the business registers. */
public record BusinessSettings(String legalName, String registeredAddress, boolean gstEnabled, String gstin) {}
