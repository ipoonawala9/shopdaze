package com.daze.admin.content.dto;

import com.daze.site.HomeSettings;
import com.daze.site.HomeSettings.Announcement;
import com.daze.site.HomeSettings.HeroSlide;
import java.time.Instant;
import java.util.List;

/** A home page edit. {@code expectedUpdatedAt} is the {@code updatedAt} the admin opened. */
public record HomeForm(Announcement announcement, List<HeroSlide> heroSlides, Instant expectedUpdatedAt) {

    public HomeSettings settings() {
        return new HomeSettings(announcement, heroSlides);
    }
}
