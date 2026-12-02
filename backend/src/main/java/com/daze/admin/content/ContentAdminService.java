package com.daze.admin.content;

import com.daze.admin.catalog.FormErrors;
import com.daze.admin.content.dto.AdminBusiness;
import com.daze.admin.content.dto.AdminCategory;
import com.daze.admin.content.dto.AdminHome;
import com.daze.admin.content.dto.AdminSettings;
import com.daze.admin.content.dto.AdminShipping;
import com.daze.admin.content.dto.BusinessForm;
import com.daze.admin.content.dto.CategoryForm;
import com.daze.admin.content.dto.ContentEdit;
import com.daze.admin.content.dto.ContentRow;
import com.daze.admin.content.dto.HomeForm;
import com.daze.admin.content.dto.ShippingForm;
import com.daze.audit.AuditService;
import com.daze.catalog.CatalogService;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.NotFoundException;
import com.daze.content.ContentService;
import com.daze.content.SiteContentDto;
import com.daze.media.CloudinaryProperties;
import com.daze.settings.BusinessSettings;
import com.daze.settings.SettingsService;
import com.daze.settings.SettingsService.Stamped;
import com.daze.settings.ShippingSettings;
import com.daze.shipping.Pincodes;
import com.daze.site.HomeSettings;
import com.daze.site.HomeSettings.Announcement;
import com.daze.site.HomeSettings.Cta;
import com.daze.site.HomeSettings.HeroSlide;
import com.daze.storefront.StorefrontRevalidator;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Admin edits to what the shop says and shows: policy pages, the announcement bar and hero banners, categories, and the
 * shipping and business settings. Each write and its audit row commit together; caches are evicted and the storefront is
 * told only after the commit.
 */
@Service
public class ContentAdminService {

    static final String STALE = "this page changed since you opened it — reload to see the latest";
    static final String HOME_STALE = "the home page changed since you opened it — reload to see the latest";
    static final String SETTINGS_STALE = "these settings changed since you opened them — reload to see the latest";
    static final String GST_NOT_BUILT = "GST invoices aren't built yet — leave this off until the developer adds them";
    static final int MIN_SLIDES = 1;
    static final int MAX_SLIDES = 6;
    static final int BODY_MAX = 50_000;
    private static final Pattern GSTIN = Pattern.compile("^\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
    private static final String CATALOG_TAG = "catalog";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final SettingsService settings;
    private final ContentService content;
    private final CatalogService catalog;
    private final StorefrontRevalidator revalidator;
    private final String cloudName;

    ContentAdminService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, SettingsService settings, ContentService content,
            CatalogService catalog, StorefrontRevalidator revalidator, CloudinaryProperties cloudinary) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.settings = settings;
        this.content = content;
        this.catalog = catalog;
        this.revalidator = revalidator;
        this.cloudName = cloudinary.cloudName();
    }

    // ---- pages ----

    public List<ContentRow> pages() {
        return jdbc.sql("select key, title, updated_at from site_content order by key")
                .query((rs, i) -> new ContentRow(rs.getString("key"), rs.getString("title"),
                        rs.getObject("updated_at", Timestamp.class).toInstant()))
                .list();
    }

    public SiteContentDto page(String key) {
        return jdbc.sql("select key, title, body_markdown, updated_at from site_content where key = :key")
                .param("key", key).query(PAGE).optional().orElseThrow(() -> new NotFoundException("page not found"));
    }

    public SiteContentDto savePage(UUID actor, String key, ContentEdit edit) {
        page(key); // unknown keys are 404 before any validation
        FormErrors.Collector errors = new FormErrors.Collector();
        String title = SiteRules.line(errors, "title", "the title", edit.title(), 1, 80);
        String body = SiteRules.markdown(edit.bodyMarkdown());
        if (body.length() > BODY_MAX) {
            errors.add("bodyMarkdown", "the page can be at most " + BODY_MAX + " characters");
        }
        requireVersion(errors, edit.expectedUpdatedAt());
        errors.throwIfAny();
        SiteContentDto saved = tx.execute(status -> {
            SiteContentDto before = jdbc.sql("select key, title, body_markdown, updated_at from site_content where key = :key for update")
                    .param("key", key).query(PAGE).optional().orElseThrow(() -> new NotFoundException("page not found"));
            if (!before.updatedAt().equals(edit.expectedUpdatedAt())) {
                throw new ConflictException(STALE);
            }
            jdbc.sql("""
                            update site_content set title = :title, body_markdown = :body,
                              updated_at = greatest(now(), updated_at + interval '1 microsecond')
                            where key = :key""")
                    .param("title", title).param("body", body).param("key", key).update();
            SiteContentDto after = page(key);
            audit.record(actor, AuditService.Actions.CONTENT_UPDATED, "content", key, pageSnapshot(before), pageSnapshot(after));
            return after;
        });
        content.evict();
        revalidator.revalidate(CATALOG_TAG);
        return saved;
    }

    private static final RowMapper<SiteContentDto> PAGE = (rs, i) -> new SiteContentDto(rs.getString("key"), rs.getString("title"),
            rs.getString("body_markdown"), rs.getObject("updated_at", Timestamp.class).toInstant());

    private static Map<String, Object> pageSnapshot(SiteContentDto p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("title", p.title());
        m.put("bodyMarkdown", p.bodyMarkdown());
        return m;
    }

    // ---- home page ----

    public AdminHome home() {
        return AdminHome.of(settings.stamped(SettingsService.HOME, HomeSettings.class));
    }

    public AdminHome saveHome(UUID actor, HomeForm form) {
        FormErrors.Collector errors = new FormErrors.Collector();
        HomeSettings clean = validateHome(errors, form.settings());
        requireVersion(errors, form.expectedUpdatedAt());
        errors.throwIfAny();
        return AdminHome.of(saveSettings(actor, SettingsService.HOME, HomeSettings.class, clean, form.expectedUpdatedAt(), HOME_STALE,
                AuditService.Actions.HOME_UPDATED));
    }

    /** The cleaned home page; only good to save when {@code errors} stays empty. */
    private HomeSettings validateHome(FormErrors.Collector errors, HomeSettings form) {
        Announcement a = form.announcement();
        boolean enabled = a != null && a.enabled();
        String text = SiteRules.line(errors, "announcement.text", "the announcement", a == null ? null : a.text(), enabled ? 1 : 0, 120);
        List<HeroSlide> raw = form.heroSlides() == null ? List.of() : form.heroSlides();
        if (raw.size() < MIN_SLIDES || raw.size() > MAX_SLIDES) {
            errors.add("heroSlides", "the home page needs " + MIN_SLIDES + "–" + MAX_SLIDES + " banners");
        }
        List<HeroSlide> slides = new ArrayList<>();
        for (int i = 0; i < Math.min(raw.size(), MAX_SLIDES); i++) {
            slides.add(slide(errors, "heroSlides[" + i + "].", raw.get(i)));
        }
        return new HomeSettings(new Announcement(enabled, text), slides);
    }

    private HeroSlide slide(FormErrors.Collector errors, String p, HeroSlide s) {
        if (s == null) {
            errors.add(p + "mediaUrl", "add a photo or video");
            return null;
        }
        String kind = s.mediaKind() == null || s.mediaKind().isBlank() ? "" : s.mediaKind().strip().toUpperCase(Locale.ROOT);
        if (!kind.equals("IMAGE") && !kind.equals("VIDEO")) {
            errors.add(p + "mediaKind", "a banner is a photo or a video");
        }
        String media = SiteRules.media(errors, p + "mediaUrl", s.mediaUrl(), true, cloudName);
        String mobile = SiteRules.media(errors, p + "mobileMediaUrl", s.mobileMediaUrl(), false, cloudName);
        SiteRules.mediaOfKind(errors, p + "mediaUrl", media, kind, cloudName);
        SiteRules.mediaOfKind(errors, p + "mobileMediaUrl", mobile, kind, cloudName);
        String poster = null;
        if (kind.equals("VIDEO")) {
            poster = SiteRules.media(errors, p + "posterUrl", s.posterUrl(), false, cloudName);
            if (poster == null) {
                errors.add(p + "posterUrl", "a video needs a still picture to show while it loads");
            }
        }
        String alt = SiteRules.line(errors, p + "alt", "the description", s.alt(), 1, 200);
        String eyebrow = SiteRules.line(errors, p + "eyebrow", "the small line", s.eyebrow(), 0, 60);
        String headline = SiteRules.line(errors, p + "headline", "the headline", s.headline(), 0, 60);
        String accent = SiteRules.line(errors, p + "headlineAccent", "the pink word", s.headlineAccent(), 0, 20);
        Cta primary = cta(errors, p + "primaryCta.", s.primaryCta());
        Cta secondary = cta(errors, p + "secondaryCta.", s.secondaryCta());
        return new HeroSlide(kind, media, mobile, poster, alt, eyebrow, headline, accent, primary, secondary);
    }

    /** A button is optional: blank label and link mean none; otherwise both are needed. */
    private static Cta cta(FormErrors.Collector errors, String p, Cta c) {
        if (c == null || (isBlank(c.label()) && isBlank(c.href()))) {
            return null;
        }
        String label = SiteRules.line(errors, p + "label", "the button text", c.label(), 1, 24);
        String href = SiteRules.href(errors, p + "href", c.href());
        return new Cta(label, href);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    // ---- categories ----

    public List<AdminCategory> categories() {
        return jdbc.sql(CATEGORY_SELECT + " order by sort_order, slug").query(CATEGORY).list();
    }

    public AdminCategory saveCategory(UUID actor, UUID id, CategoryForm form) {
        FormErrors.Collector errors = new FormErrors.Collector();
        String name = SiteRules.line(errors, "name", "the name", form.name(), 1, 40);
        String image = SiteRules.media(errors, "imageUrl", form.imageUrl(), false, cloudName);
        if (form.sortOrder() < 0 || form.sortOrder() > 999) {
            errors.add("sortOrder", "the order is 0 to 999");
        }
        errors.throwIfAny();
        AdminCategory saved = tx.execute(status -> {
            AdminCategory before = jdbc.sql(CATEGORY_SELECT + " where id = :id for update").param("id", id).query(CATEGORY).optional()
                    .orElseThrow(() -> new NotFoundException("category not found"));
            jdbc.sql("update categories set name = :name, image_url = :image, sort_order = :sort where id = :id")
                    .param("name", name).param("image", image).param("sort", form.sortOrder()).param("id", id).update();
            AdminCategory after = jdbc.sql(CATEGORY_SELECT + " where id = :id").param("id", id).query(CATEGORY).single();
            audit.record(actor, AuditService.Actions.CATEGORY_UPDATED, "category", id.toString(), before, after);
            return after;
        });
        catalog.evictAll();
        revalidator.revalidate(CATALOG_TAG);
        return saved;
    }

    private static final String CATEGORY_SELECT = "select id, slug, name, image_url, sort_order from categories";
    private static final RowMapper<AdminCategory> CATEGORY = (rs, i) -> new AdminCategory(rs.getObject("id", UUID.class),
            rs.getString("slug"), rs.getString("name"), rs.getString("image_url"), rs.getInt("sort_order"));

    // ---- settings ----

    public AdminSettings settings() {
        return new AdminSettings(AdminShipping.of(settings.stamped(SettingsService.SHIPPING, ShippingSettings.class)),
                AdminBusiness.of(settings.stamped(SettingsService.BUSINESS, BusinessSettings.class)));
    }

    public AdminShipping saveShipping(UUID actor, ShippingForm form) {
        ShippingSettings f = form.settings();
        FormErrors.Collector errors = new FormErrors.Collector();
        range(errors, "standardFeePaise", "the standard fee", f.standardFeePaise(), 0, 1_000_000);
        range(errors, "expressFeePaise", "the express fee", f.expressFeePaise(), 0, 1_000_000);
        if (f.freeShippingThresholdPaise() != null && f.freeShippingThresholdPaise() < 0) {
            errors.add("freeShippingThresholdPaise", "the free-shipping amount can't be negative — leave it blank for none");
        }
        range(errors, "markupPaise", "the markup", f.markupPaise(), 0, 100_000);
        String pincode = isBlank(f.originPincode()) ? null : f.originPincode().strip();
        if (pincode != null) {
            try {
                Pincodes.require(pincode);
            } catch (BadRequestException e) {
                errors.add("originPincode", e.getMessage());
            }
        }
        String pickup = SiteRules.line(errors, "pickupLocation", "the pickup location", f.pickupLocation(), 0, 80);
        String returns = SiteRules.text(errors, "returnAddress", "the return address", f.returnAddress(), 300);
        range(errors, "packageLengthCm", "the length", f.packageLengthCm(), 1, 200);
        range(errors, "packageBreadthCm", "the breadth", f.packageBreadthCm(), 1, 200);
        range(errors, "packageHeightCm", "the height", f.packageHeightCm(), 1, 200);
        requireVersion(errors, form.expectedUpdatedAt());
        errors.throwIfAny();
        ShippingSettings clean = new ShippingSettings(f.standardFeePaise(), f.expressFeePaise(), f.freeShippingThresholdPaise(),
                f.markupPaise(), pincode, pickup, returns, f.packageLengthCm(), f.packageBreadthCm(), f.packageHeightCm());
        return AdminShipping.of(saveSettings(actor, SettingsService.SHIPPING, ShippingSettings.class, clean, form.expectedUpdatedAt(),
                SETTINGS_STALE, AuditService.Actions.SETTINGS_UPDATED));
    }

    public AdminBusiness saveBusiness(UUID actor, BusinessForm form) {
        BusinessSettings f = form.settings();
        if (f.gstEnabled()) {
            throw new BadRequestException(GST_NOT_BUILT);
        }
        FormErrors.Collector errors = new FormErrors.Collector();
        String legalName = SiteRules.line(errors, "legalName", "the legal name", f.legalName(), 1, 120);
        String address = SiteRules.text(errors, "registeredAddress", "the registered address", f.registeredAddress(), 300);
        String registration = SiteRules.line(errors, "registrationLine", "the registration line", f.registrationLine(), 0, 120);
        String gstin = isBlank(f.gstin()) ? null : f.gstin().strip().toUpperCase(Locale.ROOT);
        if (gstin != null && !GSTIN.matcher(gstin).matches()) {
            errors.add("gstin", "a GSTIN is 15 characters, like 27ABCDE1234F1Z5");
        }
        requireVersion(errors, form.expectedUpdatedAt());
        errors.throwIfAny();
        BusinessSettings clean = new BusinessSettings(legalName, address, false, gstin, registration);
        return AdminBusiness.of(saveSettings(actor, SettingsService.BUSINESS, BusinessSettings.class, clean, form.expectedUpdatedAt(),
                SETTINGS_STALE, AuditService.Actions.SETTINGS_UPDATED));
    }

    /** Replaces one settings document, unless it changed since {@code expected} (compared under the row lock): then 409. */
    private <T> Stamped<T> saveSettings(UUID actor, String key, Class<T> type, T clean, Instant expected, String stale, String action) {
        Stamped<T> saved = tx.execute(status -> {
            Stamped<T> before = settings.lockStamped(key, type);
            if (!before.updatedAt().equals(expected)) {
                throw new ConflictException(stale);
            }
            Instant updatedAt = settings.write(key, clean);
            audit.record(actor, action, "settings", key, before.value(), clean);
            return new Stamped<>(clean, updatedAt);
        });
        settingsChanged();
        return saved;
    }

    private static void requireVersion(FormErrors.Collector errors, Instant expectedUpdatedAt) {
        if (expectedUpdatedAt == null) {
            errors.add("expectedUpdatedAt", "reload the page and try again");
        }
    }

    private static void range(FormErrors.Collector errors, String field, String label, long value, long min, long max) {
        if (value < min || value > max) {
            errors.add(field, label + " must be " + min + " to " + max);
        }
    }

    /** After the commit: drop cached settings and tell the storefront (footer, announcement and hero). */
    private void settingsChanged() {
        settings.evict();
        revalidator.revalidate(CATALOG_TAG);
    }
}
