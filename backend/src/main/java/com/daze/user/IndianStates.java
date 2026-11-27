package com.daze.user;

import java.util.List;
import java.util.Set;

/** The 28 states and 8 union territories, as shown in the address form. */
public final class IndianStates {

    public static final List<String> ALL = List.of(
            "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana",
            "Himachal Pradesh", "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur",
            "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana",
            "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal",
            "Andaman and Nicobar Islands", "Chandigarh", "Dadra and Nagar Haveli and Daman and Diu", "Delhi",
            "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry");

    private static final Set<String> SET = Set.copyOf(ALL);

    private IndianStates() {}

    public static boolean isValid(String state) {
        return state != null && SET.contains(state);
    }
}
