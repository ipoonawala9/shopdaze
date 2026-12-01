-- Collection flags (new, coming soon, hidden) and collection-wide discounts.
alter table collections
    add column is_new           boolean not null default false,
    add column discount_percent int check (discount_percent between 1 and 90),
    add column state            text    not null default 'LIVE' check (state in ('LIVE', 'COMING_SOON', 'HIDDEN')),
    add column teaser           text;

-- The one place a shopper's price comes from. A product's own sale price, lowered (never raised) by the largest
-- discount among its LIVE collections: that % off MRP, rounded down to whole rupees, never below ₹1. Exact numeric
-- arithmetic.
create view product_prices as
select p.id               as product_id,
       p.mrp_paise,
       p.sale_price_paise,
       d.discount_percent,
       case
           when d.discount_percent is null then p.sale_price_paise
           else least(p.sale_price_paise,
                      greatest(100, floor(p.mrp_paise * (100 - d.discount_percent) / 10000.0)::bigint * 100))
       end                as price_paise
from products p
left join lateral (
    select max(c.discount_percent) as discount_percent
    from product_collections pc
    join collections c on c.id = pc.collection_id
    where pc.product_id = p.id and c.state = 'LIVE'
) d on true;
