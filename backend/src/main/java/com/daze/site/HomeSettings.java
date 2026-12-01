package com.daze.site;

import java.util.List;

/**
 * The home page's editable parts: the announcement bar and the hero banners (1–6 photo or video slides). Stored as one JSON
 * row in {@code site_settings} under {@code home}; the admin replaces the whole document.
 */
public record HomeSettings(Announcement announcement, List<HeroSlide> heroSlides) {

    /** The strip above the header; hidden on the storefront when {@code enabled} is false. */
    public record Announcement(boolean enabled, String text) {}

    /**
     * One full-screen banner. {@code mediaKind} is IMAGE or VIDEO; {@code mobileMediaUrl} (optional) is a portrait crop used
     * below 640 px; {@code posterUrl} is required for VIDEO. Text and buttons are optional and render only when set.
     */
    public record HeroSlide(String mediaKind, String mediaUrl, String mobileMediaUrl, String posterUrl, String alt, String eyebrow,
            String headline, String headlineAccent, Cta primaryCta, Cta secondaryCta) {}

    /** A button: a label and a path on this site. */
    public record Cta(String label, String href) {}
}
