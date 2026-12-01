package com.daze.admin.catalog.dto;

import java.util.List;
import java.util.UUID;

/** Every image id of the product, in the order to show them. */
public record ImageOrder(List<UUID> imageIds) {}
