package com.daze.exchange.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** A customer's exchange request for one order line. Sizes, quantity and reason are checked in the service. */
public record ExchangeRequestBody(@NotNull UUID itemId, String size, Integer qty, String reason) {}
