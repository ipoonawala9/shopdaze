package com.daze.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Application settings under the {@code daze.*} prefix. */
@Validated
@ConfigurationProperties("daze")
public record DazeProperties(@NotNull @Valid Proxy proxy, @NotBlank String frontendUrl) {

    /** Shared secret the Next.js proxy sends on every API call. */
    public record Proxy(@NotBlank @Size(min = 32) String secret) {}
}
