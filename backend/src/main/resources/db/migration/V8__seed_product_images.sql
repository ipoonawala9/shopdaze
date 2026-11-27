-- Generated from scripts/assets/mapping.json (Task 8). Product photos live in frontend/public.
insert into product_images (product_id, url, alt, sort_order)
select p.id, v.url, v.alt, v.ord from products p join (values
    ('avocado-set', '/products/avocado-set/1.webp', 'Avocado Set in green / white, view 1', 0),
    ('avocado-set', '/products/avocado-set/2.webp', 'Avocado Set in green / white, view 2', 1),
    ('avocado-set', '/products/avocado-set/3.webp', 'Avocado Set in green / white, view 3', 2),
    ('avocado-set', '/products/avocado-set/4.webp', 'Avocado Set in green / white, view 4', 3),
    ('avocado-set', '/products/avocado-set/5.webp', 'Avocado Set in green / white, view 5', 4),
    ('avocado-set', '/products/avocado-set/6.webp', 'Avocado Set in green / white, view 6', 5),
    ('cherry-berry-top', '/products/cherry-berry-top/1.webp', 'Cherry Berry Top in red / white, view 1', 0),
    ('cherry-berry-top', '/products/cherry-berry-top/2.webp', 'Cherry Berry Top in red / white, view 2', 1),
    ('cherry-berry-top', '/products/cherry-berry-top/3.webp', 'Cherry Berry Top in red / white, view 3', 2),
    ('cherry-berry-top', '/products/cherry-berry-top/4.webp', 'Cherry Berry Top in red / white, view 4', 3),
    ('cherry-berry-top', '/products/cherry-berry-top/5.webp', 'Cherry Berry Top in red / white, view 5', 4),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/1.webp', 'Vanilla Latte Mini Dress in white, view 1', 0),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/2.webp', 'Vanilla Latte Mini Dress in white, view 2', 1),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/3.webp', 'Vanilla Latte Mini Dress in white, view 3', 2),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/4.webp', 'Vanilla Latte Mini Dress in white, view 4', 3),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/5.webp', 'Vanilla Latte Mini Dress in white, view 5', 4),
    ('vanilla-latte-mini-dress', '/products/vanilla-latte-mini-dress/6.webp', 'Vanilla Latte Mini Dress in white, view 6', 5),
    ('lemonade-set', '/products/lemonade-set/1.webp', 'Lemonade Set in yellow / white, view 1', 0),
    ('lemonade-set', '/products/lemonade-set/2.webp', 'Lemonade Set in yellow / white, view 2', 1),
    ('lemonade-set', '/products/lemonade-set/3.webp', 'Lemonade Set in yellow / white, view 3', 2),
    ('lemonade-set', '/products/lemonade-set/4.webp', 'Lemonade Set in yellow / white, view 4', 3),
    ('pina-colada-pants', '/products/pina-colada-pants/1.webp', 'Pina Colada Pants in white, view 1', 0),
    ('pina-colada-pants', '/products/pina-colada-pants/2.webp', 'Pina Colada Pants in white, view 2', 1),
    ('pina-colada-pants', '/products/pina-colada-pants/3.webp', 'Pina Colada Pants in white, view 3', 2),
    ('rosie-sip-mini-dress', '/products/rosie-sip-mini-dress/1.webp', 'Rosie Sip Mini Dress in multi-colour, view 1', 0),
    ('rosie-sip-mini-dress', '/products/rosie-sip-mini-dress/2.webp', 'Rosie Sip Mini Dress in multi-colour, view 2', 1),
    ('rosie-sip-mini-dress', '/products/rosie-sip-mini-dress/3.webp', 'Rosie Sip Mini Dress in multi-colour, view 3', 2),
    ('rosie-sip-mini-dress', '/products/rosie-sip-mini-dress/4.webp', 'Rosie Sip Mini Dress in multi-colour, view 4', 3)
) as v(slug, url, alt, ord) on v.slug = p.slug;

update categories set image_url = '/lifestyle/cat-' || slug || '.webp';
