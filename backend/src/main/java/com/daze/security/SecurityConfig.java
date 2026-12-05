package com.daze.security;

import com.daze.admin.AdminProperties;
import com.daze.admin.auth.AdminIpAllowlistFilter;
import com.daze.admin.auth.AdminSession;
import com.daze.admin.auth.AdminSessionFilter;
import com.daze.config.DazeProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SecurityConfig {

    /** Per-IP limits on sensitive routes. Tasks add their routes here. */
    @Bean
    List<RateLimitRule> rateLimitRules() {
        // one bucket for looking up and using emailed admin links
        RateLimitPolicy adminToken = new RateLimitPolicy("admin-token", 10, Duration.ofMinutes(15));
        return List.of(
                new RateLimitRule(HttpMethod.POST, "/api/auth/login", new RateLimitPolicy("login", 10, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/auth/signup", new RateLimitPolicy("signup", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.POST, "/api/auth/forgot-password", new RateLimitPolicy("forgot-ip", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.GET, "/api/search/suggest", new RateLimitPolicy("suggest", 30, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/newsletter", new RateLimitPolicy("newsletter", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.GET, "/api/shipping/check", new RateLimitPolicy("delivery-check", 20, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/webhooks/delhivery/*", new RateLimitPolicy("delhivery-webhook", 120, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/events", new RateLimitPolicy("events", 60, Duration.ofMinutes(1))),
                // a ceiling on what one address can store, since browser ids are free to mint
                new RateLimitRule(HttpMethod.POST, "/api/events", new RateLimitPolicy("events-daily", 500, Duration.ofDays(1))),
                new RateLimitRule(HttpMethod.GET, "/api/recommendations/for-you", new RateLimitPolicy("for-you", 60, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/account/checkout", new RateLimitPolicy("checkout-create", 20, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/account/checkout/quote", new RateLimitPolicy("checkout-quote", 30, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/account/checkout/*/verify", new RateLimitPolicy("checkout-verify", 20, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/track", new RateLimitPolicy("track", 10, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/account/uploads/exchange-photo", new RateLimitPolicy("exchange-photo", 20, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.POST, "/api/admin/auth/login", new RateLimitPolicy("admin-login", 5, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/admin/auth/verify", new RateLimitPolicy("admin-verify", 10, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.GET, "/api/admin/auth/tokens/*", adminToken),
                new RateLimitRule(HttpMethod.POST, "/api/admin/auth/enrol/*", adminToken),
                new RateLimitRule(HttpMethod.POST, "/api/admin/auth/step-up", new RateLimitPolicy("admin-step-up", 10, Duration.ofMinutes(15))));
    }

    /** Every admin route needs both: the admin role and a finished second factor. */
    static AuthorizationManager<RequestAuthorizationContext> fullAdmin() {
        return AuthorizationManagers.allOf(
                AuthorityAuthorizationManager.hasRole("ADMIN"),
                AuthorityAuthorizationManager.hasAuthority(AdminSession.MFA_VERIFIED));
    }

    /** Signed in as a customer: admin sessions, pending or verified, can't use the shop's account routes. */
    static AuthorizationManager<RequestAuthorizationContext> customer() {
        return AuthorizationManagers.allOf(
                AuthenticatedAuthorizationManager.authenticated(),
                AuthorizationManagers.not(AuthorityAuthorizationManager.hasAnyAuthority(
                        AdminSession.ROLE_ADMIN, AdminSession.PENDING_AUTHORITY)));
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JsonAuthEntryPoint jsonAuth, Clock clock, ProblemWriter problems)
            throws Exception {
        http
                .csrf(csrf -> csrf.spa().ignoringRequestMatchers("/api/webhooks/**", "/api/test/cloudinary/upload"))
                .sessionManagement(s -> s
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .sessionFixation(f -> f.changeSessionId()))
                .formLogin(f -> f.disable())
                .httpBasic(b -> b.disable())
                .logout(l -> l.disable())
                .requestCache(r -> r.disable())
                .anonymous(a -> {})
                .headers(h -> h
                        .frameOptions(f -> f.deny())
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        // the API only ever answers JSON: nothing on a response may load or frame anything
                        .contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        // TLS ends at Render and Vercel, so the request never looks secure here; send it anyway
                        .httpStrictTransportSecurity(hsts -> hsts
                                .requestMatcher(org.springframework.security.web.util.matcher.AnyRequestMatcher.INSTANCE)
                                .includeSubDomains(true)
                                .maxAgeInSeconds(63_072_000))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()")))
                .exceptionHandling(e -> e.authenticationEntryPoint(jsonAuth).accessDeniedHandler(jsonAuth))
                // not a bean: it would also be registered as a servlet filter outside the chain
                .addFilterAfter(new AdminSessionFilter(clock, problems), SecurityContextHolderFilter.class)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/admin/auth/**").permitAll()
                        .requestMatchers("/api/admin", "/api/admin/**").access(fullAdmin())
                        .requestMatchers("/api/account", "/api/account/**", "/api/auth/me", "/api/auth/resend-verification")
                        .access(customer())
                        .anyRequest().permitAll());
        return http.build();
    }

    /** Caps webhook bodies (64 KB) before anything buffers them; webhooks skip the proxy secret and CSRF. */
    @Bean
    FilterRegistrationBean<WebhookBodyLimitFilter> webhookBodyLimitFilter(ProblemWriter problems) {
        FilterRegistrationBean<WebhookBodyLimitFilter> reg = new FilterRegistrationBean<>(new WebhookBodyLimitFilter(problems, 64 * 1024));
        reg.addUrlPatterns("/api/webhooks/*");
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
        return reg;
    }

    @Bean
    FilterRegistrationBean<ProxySecretFilter> proxySecretFilter(DazeProperties props, ProblemWriter problems) {
        FilterRegistrationBean<ProxySecretFilter> reg = new FilterRegistrationBean<>(new ProxySecretFilter(props, problems));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return reg;
    }

    /**
     * Right after the proxy secret, so the client IP it checks is the proxied one. Off when the allowlist is blank.
     * Registered for every path: the filter picks admin paths itself on the decoded path, which servlet URL patterns
     * can't be relied on to do.
     */
    @Bean
    FilterRegistrationBean<AdminIpAllowlistFilter> adminIpAllowlistFilter(AdminProperties props, ClientIpResolver ipResolver,
            ProblemWriter problems) {
        FilterRegistrationBean<AdminIpAllowlistFilter> reg =
                new FilterRegistrationBean<>(new AdminIpAllowlistFilter(props, ipResolver, problems));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 11);
        return reg;
    }

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilter(List<RateLimitRule> rules, RateLimiter limiter,
            ClientIpResolver ipResolver, ProblemWriter problems) {
        FilterRegistrationBean<RateLimitFilter> reg =
                new FilterRegistrationBean<>(new RateLimitFilter(rules, limiter, ipResolver, problems));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return reg;
    }
}
