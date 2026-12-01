package com.daze.site.dto;

import com.daze.site.HomeSettings.Announcement;
import com.daze.site.HomeSettings.HeroSlide;
import java.util.List;

/** What the storefront's shell and home page read: the announcement (null when off), the hero banners and the footer line. */
public record SiteChrome(Announcement announcement, List<HeroSlide> heroSlides, Footer footer) {

    public record Footer(String legalName, String registeredAddress, String registrationLine) {}
}
