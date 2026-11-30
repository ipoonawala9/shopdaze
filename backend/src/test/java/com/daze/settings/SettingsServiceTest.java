package com.daze.settings;

import static org.assertj.core.api.Assertions.assertThat;

import com.daze.ApiTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class SettingsServiceTest extends ApiTestSupport {

    @Autowired SettingsService settings;

    @AfterEach
    void restore() {
        jdbc.sql("update site_settings set value = jsonb_set(value, '{standardFeePaise}', '9900') where key = 'shipping'").update();
        settings.evict();
    }

    @Test
    void readsSeededSettings() {
        assertThat(settings.business().legalName()).isEqualTo("Dazé");
        assertThat(settings.business().gstEnabled()).isFalse();
        assertThat(settings.shipping()).isEqualTo(new ShippingSettings(9900, 19900, null, 0, null, null, null, 30, 25, 5));
        assertThat(settings.shipping().packageLengthCm()).isEqualTo(30);
    }

    @Test
    void cachesUntilEvicted() {
        settings.shipping();
        jdbc.sql("update site_settings set value = jsonb_set(value, '{standardFeePaise}', '4900') where key = 'shipping'").update();
        assertThat(settings.shipping().standardFeePaise()).isEqualTo(9900);
        settings.evict();
        assertThat(settings.shipping().standardFeePaise()).isEqualTo(4900);
    }
}
