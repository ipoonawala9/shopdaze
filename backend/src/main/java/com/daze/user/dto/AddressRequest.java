package com.daze.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @NotNull @Size(max = 200) String name,
        @NotNull @Size(max = 20) String phone,
        @NotNull @Size(max = 300) String line1,
        @Size(max = 300) String line2,
        @NotNull @Size(max = 120) String city,
        @NotNull @Size(max = 60) String state,
        @NotNull @Pattern(regexp = "^[1-9][0-9]{5}$", message = "enter a valid 6-digit pincode") String pincode,
        Boolean isDefault) {

    /** Optional in the JSON; absent means "not the default". */
    public boolean defaultAddress() {
        return Boolean.TRUE.equals(isDefault);
    }
}
