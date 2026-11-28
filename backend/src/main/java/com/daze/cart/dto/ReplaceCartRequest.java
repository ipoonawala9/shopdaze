package com.daze.cart.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ReplaceCartRequest(@NotNull @Size(max = 20, message = "a bag can hold up to 20 different pieces") List<@Valid CartLineInput> items) {}
