create table categories (
    id         uuid primary key default gen_random_uuid(),
    slug       text not null unique check (slug ~ '^[a-z0-9-]+$'),
    name       text not null,
    sort_order int  not null default 0,
    image_url  text
);

create table collections (
    id          uuid primary key default gen_random_uuid(),
    slug        text not null unique check (slug ~ '^[a-z0-9-]+$'),
    name        text not null,
    description text,
    banner_url  text,
    sort_order  int  not null default 0
);

create table products (
    id               uuid primary key default gen_random_uuid(),
    slug             text        not null unique check (slug ~ '^[a-z0-9-]+$'),
    name             text        not null,
    nickname         text,
    description      text        not null default '',
    fabric_care      text        not null default '',
    size_fit         text        not null default '',
    colour_label     text        not null default '',
    colour_families  text[]      not null default '{}',
    pattern_tags     text[]      not null default '{}',
    category_id      uuid        not null references categories (id),
    mrp_paise        bigint      not null,
    sale_price_paise bigint      not null,
    status           text        not null default 'DRAFT' check (status in ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    featured         boolean     not null default false,
    featured_rank    int,
    sold_count       int         not null default 0,
    weight_grams     int         not null default 400 check (weight_grams > 0),
    hsn_code         text,
    created_at       timestamptz not null default now(),
    updated_at       timestamptz not null default now(),
    check (sale_price_paise > 0),
    check (sale_price_paise <= mrp_paise)
);

-- Postgres needs an immutable wrapper to use array_to_string in a generated column.
create function daze_join_tags(tags text[]) returns text
    language sql immutable parallel safe as $$ select array_to_string(tags, ' ') $$;

alter table products add column search_vector tsvector generated always as (
    setweight(to_tsvector('english', coalesce(name, '')), 'A') ||
    setweight(to_tsvector('english', coalesce(nickname, '') || ' ' || coalesce(colour_label, '') || ' ' || daze_join_tags(pattern_tags)), 'B') ||
    setweight(to_tsvector('english', coalesce(description, '')), 'C')
) stored;

create index products_search_idx on products using gin (search_vector);
create index products_name_trgm_idx on products using gin (lower(name || ' ' || coalesce(nickname, '')) gin_trgm_ops);
create index products_category_idx on products (category_id);
create index products_status_idx on products (status);

create table product_collections (
    product_id    uuid not null references products (id) on delete cascade,
    collection_id uuid not null references collections (id) on delete cascade,
    primary key (product_id, collection_id)
);

create table product_images (
    id                   uuid primary key default gen_random_uuid(),
    product_id           uuid not null references products (id) on delete cascade,
    url                  text not null,
    cloudinary_public_id text,
    alt                  text not null default '',
    sort_order           int  not null default 0
);
create index product_images_product_idx on product_images (product_id, sort_order);

create table product_variants (
    id         uuid primary key default gen_random_uuid(),
    product_id uuid   not null references products (id) on delete cascade,
    size       text   not null check (size in ('XS', 'S', 'M', 'L')),
    sku        text   not null unique,
    stock      int    not null default 0 check (stock >= 0),
    version    bigint not null default 0,
    unique (product_id, size)
);
