package com.daze.common;

import java.util.regex.Pattern;

/** Normalises Indian mobile numbers to 10 digits ("+91 98765 43210" -> "9876543210"). */
public final class IndianPhone {

    private static final Pattern MOBILE = Pattern.compile("^[6-9]\\d{9}$");

    private IndianPhone() {}

    public static String normalise(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String digits = raw.replaceAll("[\\s\\-().]", "");
        if (digits.startsWith("+91")) {
            digits = digits.substring(3);
        } else if (digits.length() == 12 && digits.startsWith("91")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (!MOBILE.matcher(digits).matches()) {
            throw new BadRequestException("enter a valid 10-digit indian mobile number");
        }
        return digits;
    }
}
