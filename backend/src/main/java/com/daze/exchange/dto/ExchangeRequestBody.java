package com.daze.exchange.dto;

import com.daze.media.UploadedImage;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/**
 * A customer's exchange request for one order line. Sizes, quantity, reason and photos are checked in the service;
 * {@code photos} may be null (none), at most 3.
 */
public record ExchangeRequestBody(@NotNull UUID itemId, String size, Integer qty, String reason, List<UploadedImage> photos) {}
