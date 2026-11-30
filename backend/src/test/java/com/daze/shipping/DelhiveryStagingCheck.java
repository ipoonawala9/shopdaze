package com.daze.shipping;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Opt-in contract check against Delhivery's real API (read-only calls). Skipped unless DELHIVERY_TOKEN
 * is set. Run once the client's token arrives:
 * DELHIVERY_TOKEN=… DELHIVERY_ORIGIN_PIN=… mvn -q test -Dtest=DelhiveryStagingCheck
 */
@EnabledIfEnvironmentVariable(named = "DELHIVERY_TOKEN", matches = ".+")
class DelhiveryStagingCheck {

    private final DelhiveryClient client = new HttpDelhiveryClient(RestClient.builder(),
            new DelhiveryProperties(System.getenv().getOrDefault("DELHIVERY_BASE_URL", "https://staging-express.delhivery.com"),
                    System.getenv("DELHIVERY_TOKEN"), ""),
            JsonMapper.builder().build());

    @Test
    void serviceabilityParses() {
        assertThat(client.serviceability("400050")).isPresent();
    }

    @Test
    void chargesParse() {
        String origin = System.getenv().getOrDefault("DELHIVERY_ORIGIN_PIN", "400001");
        assertThat(client.chargesPaise(ShippingMethod.STANDARD, origin, "400050", 500)).isPositive();
        assertThat(client.chargesPaise(ShippingMethod.EXPRESS, origin, "400050", 500)).isPositive();
    }
}
