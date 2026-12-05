package com.daze.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Under the {@code prod} profile the API refuses to start with a development-only setting, and says which
 * environment variable to fix. Problems stop startup; warnings are logged.
 */
@Component
@Profile("prod")
public class ProductionReadiness implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(ProductionReadiness.class);
    private static final Set<String> TEST_PROFILES = Set.of("local", "e2e", "test");
    /** Proxy secrets published in this (public) repository: README, memory check, browser and API tests. */
    private static final Set<String> PUBLISHED_SECRETS = Set.of(
            "local-dev-proxy-secret-change-me-0123456789",
            "memory-check-secret-0123456789abcdef0123",
            "test-proxy-secret-0123456789abcdef0123456789");

    private final Environment env;

    ProductionReadiness(Environment env) {
        this.env = env;
    }

    @Override
    public void afterPropertiesSet() {
        warnings(env).forEach(w -> log.warn("production config: {}", w));
        List<String> problems = problems(env);
        if (!problems.isEmpty()) {
            throw new IllegalStateException("refusing to start in production:\n - " + String.join("\n - ", problems));
        }
    }

    public static List<String> problems(Environment env) {
        List<String> out = new ArrayList<>();
        for (String profile : env.getActiveProfiles()) {
            if (TEST_PROFILES.contains(profile)) {
                out.add("SPRING_PROFILES_ACTIVE includes the test-only profile '" + profile + "'");
            }
        }
        String db = value(env, "spring.datasource.url");
        if (db.isEmpty() || db.contains("localhost") || db.contains("127.0.0.1")) {
            out.add("DATABASE_URL points at this machine; use the Neon URL");
        }
        String secret = value(env, "daze.proxy.secret");
        if (secret.length() < 32) {
            out.add("PROXY_SECRET must be at least 32 characters");
        } else if (PUBLISHED_SECRETS.contains(secret)) {
            out.add("PROXY_SECRET is a value published in the code; generate a new one (openssl rand -hex 32)");
        }
        if (!value(env, "daze.frontend-url").startsWith("https://")) {
            out.add("FRONTEND_URL must be the https:// storefront address");
        }
        if (!"true".equalsIgnoreCase(value(env, "daze.cookies.secure", "true"))) {
            out.add("COOKIES_SECURE must be true (cookies only over https)");
        }
        // anything but smtp keeps email in memory, so a typo would silently stop every email
        String email = value(env, "daze.email.provider", "log");
        if (!email.equalsIgnoreCase("smtp")) {
            out.add("DAZE_EMAIL_PROVIDER is '" + email + "', so no email would leave the server; set it to smtp");
        } else if (value(env, "spring.mail.password").isEmpty()) {
            out.add("SPRING_MAIL_PASSWORD is blank, so email can't be sent");
        }
        requireSet(env, out, "daze.razorpay.key-id", "RAZORPAY_KEY_ID");
        requireSet(env, out, "daze.razorpay.key-secret", "RAZORPAY_KEY_SECRET");
        requireSet(env, out, "daze.razorpay.webhook-secret", "RAZORPAY_WEBHOOK_SECRET");
        return out;
    }

    public static List<String> warnings(Environment env) {
        List<String> out = new ArrayList<>();
        if (value(env, "daze.razorpay.key-id").startsWith("rzp_test_")) {
            out.add("RAZORPAY_KEY_ID is a test key: payments are pretend until it's the live key");
        }
        if (!value(env, "daze.delhivery.token").isEmpty() && value(env, "daze.delhivery.base-url").contains("staging")) {
            out.add("DELHIVERY_BASE_URL is Delhivery's staging site: shipments made there are never picked up");
        }
        return out;
    }

    private static void requireSet(Environment env, List<String> out, String property, String variable) {
        if (value(env, property).isEmpty()) {
            out.add(variable + " is blank");
        }
    }

    private static String value(Environment env, String property) {
        return value(env, property, "");
    }

    private static String value(Environment env, String property, String fallback) {
        String v = env.getProperty(property);
        return v == null ? fallback : v.strip();
    }
}
