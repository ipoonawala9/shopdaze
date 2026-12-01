package com.daze.admin.orders.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public record PickupRequest(LocalDate date, LocalTime time, Integer expectedCount) {}
