package com.daze.admin.content.dto;

import com.daze.settings.SettingsService.Stamped;
import com.daze.site.HomeSettings;
import com.daze.site.HomeSettings.Announcement;
import com.daze.site.HomeSettings.HeroSlide;
import java.time.Instant;
import java.util.List;

/** The home page for the admin's form, with the version a save must send back as {@code expectedUpdatedAt}. */
public record AdminHome(Announcement announcement, List<HeroSlide> heroSlides, Instant updatedAt) {

    public static AdminHome of(Stamped<HomeSettings> s) {
        return new AdminHome(s.value().announcement(), s.value().heroSlides(), s.updatedAt());
    }
}
