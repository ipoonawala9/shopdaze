package com.daze.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Application settings under the {@code daze.*} prefix. */
@Validated
@ConfigurationProperties("daze")
public record DazeProperties(
        @NotNull @Valid Proxy proxy,
        @NotBlank String frontendUrl,
        @DefaultValue Cookies cookies,
        @DefaultValue Email email) {

    /** Shared secret the Next.js proxy sends on every API call. */
    public record Proxy(@NotBlank @Size(min = 32) String secret) {}

    /** {@code secure=true} in production: TLS ends at Render's proxy, so the request itself looks plain HTTP. */
    public record Cookies(@DefaultValue("true") boolean secure) {}

    /**
     * {@code provider}: "log" (default, nothing leaves the server) or "smtp". {@code ops}: where shop
     * notifications (exchange requests) go.
     */
    public record Email(@DefaultValue("log") String provider, @DefaultValue("hey.shopdaze@gmail.com") String from,
            @DefaultValue("hey.shopdaze@gmail.com") String ops) {}
}
