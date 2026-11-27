insert into categories (slug, name, sort_order) values
    ('sets', 'sets', 1), ('tops', 'tops', 2), ('dresses', 'dresses', 3), ('bottoms', 'bottoms', 4);

insert into collections (slug, name, description, sort_order) values
    ('whats-on-the-menu', 'what''s on the menu?', 'collection 1 — playful prints, sunny stripes and easy silhouettes, now 25% off.', 1);

with fabric as (
    select 'Linen-cotton blend. Gentle hand wash or machine wash on a delicate cycle. Wash with similar colours. Do not bleach. Dry in shade and iron on low heat.'::text as care
)
insert into products (slug, name, nickname, description, fabric_care, size_fit, colour_label, colour_families, pattern_tags,
                      category_id, mrp_paise, sale_price_paise, status, featured, featured_rank, created_at)
select v.slug, v.name, v.nickname, v.description, fabric.care, v.size_fit, v.colour_label, v.colour_families, v.pattern_tags,
       (select id from categories where slug = v.category), v.mrp, v.sale, 'ACTIVE', true, v.rank,
       now() - make_interval(mins => v.rank)
from fabric, (values
    ('avocado-set', 'Avocado Set', 'green set',
     'A playful striped co-ord set made for days when you want to keep things fun and effortless. Featuring a unique print, this set brings together comfort, colour and an easy-to-style silhouette.',
     'Designed for a comfortable fit. Available in multiple sizes. Please refer to the size chart for exact measurements.',
     'Green / White', array['green','white'], array['stripe','print'], 'sets', 169900, 127400, 1),
    ('cherry-berry-top', 'Cherry Berry Top', 'red top',
     'A playful statement checkered top featuring a fun print and a charming tie-back detail. Perfect for adding a little colour and personality to your everyday wardrobe.',
     'Designed for a comfortable and flattering fit. Please refer to the size chart for exact measurements.',
     'Red / White', array['red','white'], array['check','print','tie-back'], 'tops', 119900, 89900, 2),
    ('vanilla-latte-mini-dress', 'Vanilla Latte Mini Dress', 'white dress',
     'A timeless white mini dress with a playful yet feminine feel. Easy, breezy and versatile, it''s perfect for brunch dates, daytime outings and little getaways.',
     'Designed for a comfortable fit. Please refer to the size chart for exact measurements.',
     'White', array['white'], array['solid'], 'dresses', 149900, 112400, 3),
    ('lemonade-set', 'Lemonade Set', 'yellow set',
     'A cheerful yellow striped co-ord set that brings a little sunshine to your wardrobe. Designed for effortless styling, it''s perfect for sunny days, holidays and casual outings.',
     'Designed for a comfortable fit. Please refer to the size chart for exact measurements.',
     'Yellow / White', array['yellow','white'], array['stripe'], 'sets', 169900, 127400, 4),
    ('pina-colada-pants', 'Pina Colada Pants', 'white pants',
     'Your go-to white pants for effortless everyday styling. Easy to pair with your favourite tops, these versatile pants are made for everything from casual outings to vacation dressing.',
     'Designed for a comfortable fit. Please refer to the size chart for exact measurements.',
     'White', array['white'], array['solid'], 'bottoms', 129900, 97400, 5),
    ('rosie-sip-mini-dress', 'Rosie Sip Mini Dress', 'peach striped dress',
     'A pretty multi-coloured striped mini dress that brings together playful charm and effortless style. Perfect for brunch dates, garden afternoons and your next little getaway.',
     'Designed for a comfortable fit. Please refer to the size chart for exact measurements.',
     'Multi-colour', array['peach','pink','multi'], array['stripe'], 'dresses', 149900, 112400, 6)
) as v(slug, name, nickname, description, size_fit, colour_label, colour_families, pattern_tags, category, mrp, sale, rank);

insert into product_collections (product_id, collection_id)
select p.id, c.id from products p cross join collections c where c.slug = 'whats-on-the-menu';

insert into product_variants (product_id, size, sku, stock)
select p.id, s.size,
       'DZ-' || upper(replace(p.slug, '-', '')) || '-' || s.size,
       10
from products p
cross join (values ('XS', 1), ('S', 2), ('M', 3), ('L', 4)) as s(size, ord);
