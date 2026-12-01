package com.daze.settings;

/**
 * Company details for receipts and the storefront footer. {@code registrationLine} (optional) is shown under the company
 * name, e.g. an LLPIN. GST stays off until the business registers and GST invoices are built.
 */
public record BusinessSettings(String legalName, String registeredAddress, boolean gstEnabled, String gstin, String registrationLine) {}
