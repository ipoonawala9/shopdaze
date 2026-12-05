package com.daze.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;

class ProductionReadinessTest {

    private static MockEnvironment valid() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        env.setProperty("spring.datasource.url", "jdbc:postgresql://ep-calm-sea-123.ap-south-1.aws.neon.tech/daze?sslmode=require");
        env.setProperty("daze.proxy.secret", "x".repeat(40));
        env.setProperty("daze.frontend-url", "https://shopdaze.vercel.app");
        env.setProperty("daze.cookies.secure", "true");
        env.setProperty("daze.email.provider", "smtp");
        env.setProperty("spring.mail.password", "app-password");
        env.setProperty("daze.razorpay.key-id", "rzp_live_abc123");
        env.setProperty("daze.razorpay.key-secret", "secret");
        env.setProperty("daze.razorpay.webhook-secret", "whsec");
        return env;
    }

    @Test
    void validProdConfigHasNoProblems() {
        assertThat(ProductionReadiness.problems(valid())).isEmpty();
        assertThat(ProductionReadiness.warnings(valid())).isEmpty();
    }

    @Test
    void emailThatStaysInMemory() {
        MockEnvironment env = valid();
        env.setProperty("daze.email.provider", "log");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("DAZE_EMAIL_PROVIDER");
        MockEnvironment unset = valid(); // unset falls back to "log", like the app's default
        unset.setProperty("daze.email.provider", "");
        assertThat(ProductionReadiness.problems(unset)).anyMatch(p -> p.contains("DAZE_EMAIL_PROVIDER"));
    }

    @Test
    void smtpWithoutAPassword() {
        MockEnvironment env = valid();
        env.setProperty("spring.mail.password", "");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("SPRING_MAIL_PASSWORD");
    }

    @Test
    void insecureCookies() {
        MockEnvironment env = valid();
        env.setProperty("daze.cookies.secure", "false");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("COOKIES_SECURE");
    }

    @Test
    void localDatabase() {
        for (String url : new String[] {"jdbc:postgresql://localhost:5432/daze", "jdbc:postgresql://127.0.0.1/daze"}) {
            MockEnvironment env = valid();
            env.setProperty("spring.datasource.url", url);
            assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("DATABASE_URL");
        }
    }

    @Test
    void shortProxySecret() {
        MockEnvironment env = valid();
        env.setProperty("daze.proxy.secret", "too-short");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("PROXY_SECRET");
    }

    @Test
    void plainHttpStorefront() {
        MockEnvironment env = valid();
        env.setProperty("daze.frontend-url", "http://localhost:3000");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("FRONTEND_URL");
    }

    @Test
    void missingRazorpayKeys() {
        for (String[] key : new String[][] {{"daze.razorpay.key-id", "RAZORPAY_KEY_ID"},
                {"daze.razorpay.key-secret", "RAZORPAY_KEY_SECRET"}, {"daze.razorpay.webhook-secret", "RAZORPAY_WEBHOOK_SECRET"}}) {
            MockEnvironment env = valid();
            env.setProperty(key[0], " ");
            assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains(key[1]);
        }
    }

    @Test
    void testOnlyProfilesAlongsideProd() {
        MockEnvironment env = valid();
        env.setActiveProfiles("prod", "e2e");
        assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("SPRING_PROFILES_ACTIVE");
    }

    @Test
    void everyProblemIsListedAtOnce() {
        MockEnvironment env = valid();
        env.setProperty("daze.cookies.secure", "false");
        env.setProperty("daze.frontend-url", "http://x");
        assertThat(ProductionReadiness.problems(env)).hasSize(2);
    }

    @Test
    void testRazorpayKeysAreAllowedButFlagged() {
        MockEnvironment env = valid();
        env.setProperty("daze.razorpay.key-id", "rzp_test_abc123");
        assertThat(ProductionReadiness.problems(env)).isEmpty();
        assertThat(ProductionReadiness.warnings(env)).singleElement().asString().contains("RAZORPAY_KEY_ID");
    }

    @Test
    void startupFailsUnderProdWithDevSettings() {
        new ApplicationContextRunner()
                .withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("prod"))
                .withPropertyValues("daze.cookies.secure=false", "daze.frontend-url=http://localhost:3000")
                .withUserConfiguration(ProductionReadiness.class)
                .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                        .rootCause().hasMessageContaining("COOKIES_SECURE").hasMessageContaining("FRONTEND_URL"));
    }

    @Test
    void noCheckOutsideProd() {
        new ApplicationContextRunner()
                .withPropertyValues("daze.cookies.secure=false")
                .withUserConfiguration(ProductionReadiness.class)
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(ProductionReadiness.class));
    }

    @Test
    void anEmailProviderTheAppDoesntKnow() {
        // anything but smtp falls back to keeping email in memory, so a typo would silently stop all email
        for (String typo : new String[] {"gmail", "smtpp"}) {
            MockEnvironment env = valid();
            env.setProperty("daze.email.provider", typo);
            assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("DAZE_EMAIL_PROVIDER");
        }
        MockEnvironment caps = valid();
        caps.setProperty("daze.email.provider", "SMTP");
        caps.setProperty("spring.mail.password", "");
        assertThat(ProductionReadiness.problems(caps)).singleElement().asString().contains("SPRING_MAIL_PASSWORD");
    }

    @Test
    void theRepositorysPublishedSecretsAreRefused() {
        // the repo is public: these values are in the README, the memory check and the browser tests
        for (String published : new String[] {"local-dev-proxy-secret-change-me-0123456789",
                "memory-check-secret-0123456789abcdef0123", "test-proxy-secret-0123456789abcdef0123456789"}) {
            MockEnvironment env = valid();
            env.setProperty("daze.proxy.secret", published);
            assertThat(ProductionReadiness.problems(env)).singleElement().asString().contains("PROXY_SECRET");
        }
    }

    @Test
    void stagingCourierIsFlagged() {
        MockEnvironment env = valid();
        env.setProperty("daze.delhivery.token", "live-token");
        env.setProperty("daze.delhivery.base-url", "https://staging-express.delhivery.com");
        assertThat(ProductionReadiness.problems(env)).isEmpty();
        assertThat(ProductionReadiness.warnings(env)).singleElement().asString().contains("DELHIVERY_BASE_URL");
        env.setProperty("daze.delhivery.base-url", "https://track.delhivery.com");
        assertThat(ProductionReadiness.warnings(env)).isEmpty();
    }
}
