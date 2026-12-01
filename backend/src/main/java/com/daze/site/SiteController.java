package com.daze.site;

import com.daze.settings.BusinessSettings;
import com.daze.settings.SettingsService;
import com.daze.site.dto.SiteChrome;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public: the storefront's announcement bar, hero banners and footer details. Read through the settings cache. */
@RestController
class SiteController {

    private final SettingsService settings;

    SiteController(SettingsService settings) {
        this.settings = settings;
    }

    @GetMapping("/api/site")
    SiteChrome site() {
        HomeSettings home = settings.home();
        BusinessSettings business = settings.business();
        HomeSettings.Announcement announcement = home.announcement() != null && home.announcement().enabled() ? home.announcement() : null;
        return new SiteChrome(announcement, home.heroSlides(),
                new SiteChrome.Footer(business.legalName(), business.registeredAddress(), business.registrationLine()));
    }
}
