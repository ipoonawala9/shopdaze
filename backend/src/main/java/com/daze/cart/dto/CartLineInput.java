package com.daze.cart.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A bag line as the browser sends it. Any price fields it includes are ignored. */
public record CartLineInput(@NotBlank @Size(max = 60) String slug, @NotBlank @Size(max = 4) String size, @Min(1) int qty) {}
