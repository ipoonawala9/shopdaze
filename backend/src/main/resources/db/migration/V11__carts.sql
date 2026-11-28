create table carts (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid        not null unique references users (id) on delete cascade,
    updated_at timestamptz not null default now()
);

create table cart_items (
    cart_id    uuid not null references carts (id) on delete cascade,
    variant_id uuid not null references product_variants (id) on delete cascade,
    qty        int  not null check (qty between 1 and 5),
    position   int  not null,
    primary key (cart_id, variant_id)
);
