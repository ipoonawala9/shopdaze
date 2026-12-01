package com.daze.shipment;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** A booked carrier pickup; {@code pickupId} is the carrier's reference for it. */
public record PickupView(UUID id, LocalDate date, LocalTime time, int expectedCount, String pickupId, Instant createdAt) {}
