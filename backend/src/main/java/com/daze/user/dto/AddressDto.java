package com.daze.user.dto;

import com.daze.user.Address;
import java.util.UUID;

public record AddressDto(UUID id, String name, String phone, String line1, String line2, String city, String state,
        String pincode, boolean isDefault) {

    public static AddressDto of(Address a) {
        return new AddressDto(a.getId(), a.getName(), a.getPhone(), a.getLine1(), a.getLine2(), a.getCity(),
                a.getState(), a.getPincode(), a.isDefault());
    }
}
