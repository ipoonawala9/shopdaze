alter table product_images
    add column kind text not null default 'IMAGE' check (kind in ('IMAGE', 'VIDEO')),
    add column poster_url text;
