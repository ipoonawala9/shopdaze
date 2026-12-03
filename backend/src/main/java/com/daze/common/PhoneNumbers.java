package com.daze.common;

import java.util.regex.Pattern;

/**
 * An account's mobile number in E.164 ("+919876543210"). Numbers without a country code are Indian; +91 numbers must be
 * valid Indian mobiles; other countries only have to look like a full international number. Delivery addresses use
 * {@link IndianPhone} instead.
 */
public final class PhoneNumbers {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{6,14}$");

    private PhoneNumbers() {}

    /** Null when blank. */
    public static String normalise(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.replaceAll("[\\s\\-().]", "");
        if (s.isEmpty()) {
            throw invalid(); // only punctuation
        }
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        }
        try {
            if (!s.startsWith("+") || s.startsWith("+91")) {
                return "+91" + IndianPhone.normalise(s);
            }
        } catch (BadRequestException e) {
            throw invalid();
        }
        if (!E164.matcher(s).matches()) {
            throw invalid();
        }
        return s;
    }

    private static BadRequestException invalid() {
        return new BadRequestException("enter a valid mobile number with its country code");
    }
}
