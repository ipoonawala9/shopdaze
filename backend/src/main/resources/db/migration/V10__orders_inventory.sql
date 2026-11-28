create sequence order_number_seq start 10001;

create table orders (
    id                  uuid primary key default gen_random_uuid(),
    number              text        not null unique,
    user_id             uuid        not null references users (id),
    status              text        not null check (status in ('PENDING_PAYMENT', 'PAID', 'EXPIRED', 'CANCELLED', 'REFUNDED', 'NEEDS_ATTENTION')),
    subtotal_paise      bigint      not null check (subtotal_paise >= 0),
    discount_paise      bigint      not null default 0 check (discount_paise >= 0),
    shipping_paise      bigint      not null check (shipping_paise >= 0),
    tax_paise           bigint      not null default 0 check (tax_paise >= 0),
    total_paise         bigint      not null,
    shipping_method     text        not null check (shipping_method in ('STANDARD', 'EXPRESS')),
    packaging_name      text        not null,
    contact_email       text        not null,
    ship_name           text        not null,
    ship_phone          text        not null,
    ship_line1          text        not null,
    ship_line2          text,
    ship_city           text        not null,
    ship_state          text        not null,
    ship_pincode        text        not null,
    idempotency_key     uuid        not null,
    razorpay_order_id   text unique,
    razorpay_payment_id text unique,
    expires_at          timestamptz not null,
    paid_at             timestamptz,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now(),
    unique (user_id, idempotency_key),
    check (total_paise = subtotal_paise - discount_paise + shipping_paise + tax_paise)
);
create index orders_user_idx on orders (user_id, created_at desc);
create index orders_pending_idx on orders (expires_at) where status = 'PENDING_PAYMENT';

create table order_items (
    id               uuid primary key default gen_random_uuid(),
    order_id         uuid   not null references orders (id) on delete cascade,
    product_id       uuid   not null,
    variant_id       uuid   not null references product_variants (id),
    product_name     text   not null,
    slug             text   not null,
    size             text   not null,
    image_url        text,
    unit_price_paise bigint not null,
    mrp_paise        bigint not null,
    qty              int    not null check (qty between 1 and 5),
    hsn_code         text,
    tax_rate_bp      int    not null default 0,
    tax_paise        bigint not null default 0,
    line_total_paise bigint not null
);
create index order_items_order_idx on order_items (order_id);

create table stock_reservations (
    id          uuid primary key default gen_random_uuid(),
    order_id    uuid        not null references orders (id) on delete cascade,
    variant_id  uuid        not null references product_variants (id),
    qty         int         not null check (qty > 0),
    expires_at  timestamptz not null,
    released_at timestamptz,
    consumed_at timestamptz
);
create index stock_reservations_open_idx on stock_reservations (variant_id) where released_at is null and consumed_at is null;
create index stock_reservations_order_idx on stock_reservations (order_id);

create table payments (
    id                  uuid primary key default gen_random_uuid(),
    order_id            uuid        not null references orders (id),
    razorpay_payment_id text        not null unique,
    amount_paise        bigint,
    status              text        not null check (status in ('AUTHORIZED', 'CAPTURED', 'FAILED', 'REFUNDED')),
    method              text,
    signature_verified  boolean     not null default false,
    source              text        not null check (source in ('CHECKOUT', 'WEBHOOK')),
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now()
);
create index payments_order_idx on payments (order_id);

create table refunds (
    id                  uuid primary key default gen_random_uuid(),
    order_id            uuid        not null references orders (id),
    razorpay_payment_id text        not null,
    razorpay_refund_id  text unique,
    amount_paise        bigint      not null check (amount_paise > 0),
    reason              text        not null,
    created_at          timestamptz not null default now()
);

create table webhook_events (
    event_id     text primary key,
    event        text        not null,
    received_at  timestamptz not null default now(),
    processed_at timestamptz
);
