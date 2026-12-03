-- "coming soon" is already the collection's label; the teaser is for a date or a hint.
update collections set teaser = null where slug = 'christmas' and teaser = 'coming soon';

-- The menu's intro, without the collection number or a discount that may change. Only if nobody has rewritten it.
update collections set description = 'playful prints, sunny stripes and easy silhouettes.'
where slug = 'whats-on-the-menu' and description = 'collection 1 — playful prints, sunny stripes and easy silhouettes, now 25% off.';
