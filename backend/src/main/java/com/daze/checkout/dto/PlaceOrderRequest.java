package com.daze.checkout.dto;

import com.daze.shipping.ShippingMethod;
import com.daze.user.dto.AddressRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Either {@code addressId} (saved) or {@code address} (new). Prices are never accepted from the client. */
public record PlaceOrderRequest(
        @NotNull UUID idempotencyKey,
        UUID addressId,
        @Valid AddressRequest address,
        Boolean saveAddress,
        @NotNull ShippingMethod shippingMethod,
        @Size(max = 200) String packagingName) {

    /** Optional in the JSON; absent means "don't save". */
    public boolean shouldSaveAddress() {
        return Boolean.TRUE.equals(saveAddress);
    }
}
