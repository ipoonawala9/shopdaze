package com.daze.shipping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.common.BadRequestException;
import com.daze.settings.SettingsService;
import com.daze.settings.ShippingSettings;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlatRateShippingQuoterTest {

    private static FlatRateShippingQuoter quoter(ShippingSettings s) {
        return new FlatRateShippingQuoter(new SettingsService(null, null) {
            @Override public ShippingSettings shipping() { return s; }
        });
    }

    private static final ShippingSettings DEFAULTS = new ShippingSettings(9900, 19900, null, 0, null, null, null, 30, 25, 5);

    @Test
    void defaultFees() {
        List<ShippingOption> options = quoter(DEFAULTS).options("400050", 254800, 800);
        assertThat(options).extracting(ShippingOption::method).containsExactly(ShippingMethod.STANDARD, ShippingMethod.EXPRESS);
        assertThat(options).extracting(ShippingOption::feePaise).containsExactly(9900L, 19900L);
        assertThat(options.get(0).label()).isEqualTo("standard");
        assertThat(options.get(0).estimate()).isEqualTo("7–15 business days");
        assertThat(options.get(1).estimate()).isEqualTo("faster delivery");
    }

    @Test
    void markupAdded() {
        assertThat(quoter(new ShippingSettings(9900, 19900, null, 1000, null, null, null, 30, 25, 5)).options("400050", 100, 400))
                .extracting(ShippingOption::feePaise).containsExactly(10900L, 20900L);
    }

    @Test
    void freeStandardAboveThreshold() {
        assertThat(quoter(new ShippingSettings(9900, 19900, 200000L, 0, null, null, null, 30, 25, 5)).options("400050", 254800, 800))
                .extracting(ShippingOption::feePaise).containsExactly(0L, 19900L);
        assertThat(quoter(new ShippingSettings(9900, 19900, 200000L, 0, null, null, null, 30, 25, 5)).options("400050", 199999, 800))
                .extracting(ShippingOption::feePaise).containsExactly(9900L, 19900L);
    }

    @Test
    void badPincode() {
        assertThatThrownBy(() -> quoter(DEFAULTS).options("012345", 100, 400))
                .isInstanceOf(BadRequestException.class).hasMessage("enter a valid 6-digit pincode");
    }
}
