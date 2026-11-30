package com.daze.security;

import com.daze.config.DazeProperties;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SecurityConfig {

    /** Per-IP limits on sensitive routes. Tasks add their routes here. */
    @Bean
    List<RateLimitRule> rateLimitRules() {
        return List.of(
                new RateLimitRule(HttpMethod.POST, "/api/auth/login", new RateLimitPolicy("login", 10, Duration.ofMinutes(15))),
                new RateLimitRule(HttpMethod.POST, "/api/auth/signup", new RateLimitPolicy("signup", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.POST, "/api/auth/forgot-password", new RateLimitPolicy("forgot-ip", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.GET, "/api/search/suggest", new RateLimitPolicy("suggest", 30, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/newsletter", new RateLimitPolicy("newsletter", 5, Duration.ofHours(1))),
                new RateLimitRule(HttpMethod.GET, "/api/shipping/check", new RateLimitPolicy("delivery-check", 20, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/webhooks/delhivery/*", new RateLimitPolicy("delhivery-webhook", 120, Duration.ofMinutes(1))),
                new RateLimitRule(HttpMethod.POST, "/api/track", new RateLimitPolicy("track", 10, Duration.ofMinutes(15))));
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JsonAuthEntryPoint jsonAuth) throws Exception {
        http
                .csrf(csrf -> csrf.spa().ignoringRequestMatchers("/api/webhooks/**"))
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
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)))
                .exceptionHandling(e -> e.authenticationEntryPoint(jsonAuth).accessDeniedHandler(jsonAuth))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/account/**", "/api/auth/resend-verification").authenticated()
                        .requestMatchers("/api/admin/**").denyAll()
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

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilter(List<RateLimitRule> rules, RateLimiter limiter,
            ClientIpResolver ipResolver, ProblemWriter problems) {
        FilterRegistrationBean<RateLimitFilter> reg =
                new FilterRegistrationBean<>(new RateLimitFilter(rules, limiter, ipResolver, problems));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return reg;
    }
}
