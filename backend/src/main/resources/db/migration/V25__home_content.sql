-- The home page's announcement bar and hero banners, editable from the admin (Plan 4, Task 9). One photo slide with one
-- button to start; the shop adds more photos or videos from the admin.
insert into site_settings (key, value) values
    ('home', '{
      "announcement": {"enabled": true, "text": "25% off collection 1 · every order packed with your name on it"},
      "heroSlides": [{
        "mediaKind": "IMAGE",
        "mediaUrl": "/lifestyle/hero-1.webp",
        "mobileMediaUrl": null,
        "posterUrl": null,
        "alt": "Three friends in a garden wearing the Vanilla Latte Mini Dress, the Avocado Set and the Cherry Berry Top",
        "eyebrow": null,
        "headline": null,
        "headlineAccent": null,
        "primaryCta": {"label": "shop now", "href": "/shop"},
        "secondaryCta": null
      }]
    }'::jsonb);

-- A line under the company name in the footer (e.g. an LLPIN or CIN), shown when set.
update site_settings set value = value || '{"registrationLine": null}'::jsonb, updated_at = now() where key = 'business';
