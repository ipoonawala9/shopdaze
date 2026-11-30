-- Size exchanges. An approved exchange opens a ₹0 replacement order (kind EXCHANGE) that waits for the
-- customer's return, then ships through the normal shipment flow.
alter table orders add column kind text not null default 'SALE' check (kind in ('SALE', 'EXCHANGE'));
alter table orders add column exchange_of uuid references orders (id);
alter table orders drop constraint orders_status_check;
alter table orders add constraint orders_status_check
    check (status in ('PENDING_PAYMENT', 'PAID', 'EXPIRED', 'CANCELLED', 'REFUNDED', 'NEEDS_ATTENTION', 'AWAITING_RETURN'));

create table exchange_requests (
    id                   uuid primary key default gen_random_uuid(),
    order_id             uuid        not null references orders (id),
    order_item_id        uuid        not null references order_items (id),
    user_id              uuid        not null references users (id),
    qty                  int         not null check (qty between 1 and 5),
    requested_size       text        not null check (requested_size in ('XS', 'S', 'M', 'L')),
    reason               text        not null,
    status               text        not null check (status in ('REQUESTED', 'APPROVED', 'REJECTED', 'RECEIVED', 'CANCELLED')),
    admin_note           text,
    replacement_order_id uuid references orders (id),
    created_at           timestamptz not null default now(),
    decided_at           timestamptz,
    received_at          timestamptz,
    updated_at           timestamptz not null default now()
);
-- At most one live or completed exchange per order line; rejected and cancelled ones don't count.
create unique index exchange_requests_line_uidx on exchange_requests (order_item_id) where status not in ('REJECTED', 'CANCELLED');
create index exchange_requests_order_idx on exchange_requests (order_id);
