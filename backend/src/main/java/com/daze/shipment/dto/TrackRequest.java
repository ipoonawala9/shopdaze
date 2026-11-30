package com.daze.shipment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TrackRequest(@NotBlank @Size(max = 40) String orderNumber, @NotBlank @Size(max = 254) String email) {}
