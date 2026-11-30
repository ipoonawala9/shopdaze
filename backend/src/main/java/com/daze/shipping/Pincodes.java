package com.daze.shipping;

import com.daze.common.BadRequestException;
import java.util.regex.Pattern;

/** Indian pincodes: six digits, not starting with 0. */
public final class Pincodes {

    private static final Pattern PINCODE = Pattern.compile("^[1-9]\\d{5}$");

    private Pincodes() {}

    public static String require(String pincode) {
        if (pincode == null || !PINCODE.matcher(pincode).matches()) {
            throw new BadRequestException("enter a valid 6-digit pincode");
        }
        return pincode;
    }
}
