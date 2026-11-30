-- One Delhivery shipment per order at a time. FAILED and CANCELLED rows stay as history and don't
-- block creating a new one. CREATING marks a shipment whose Delhivery call is in flight.
create table shipments (
    id                  uuid primary key default gen_random_uuid(),
    order_id            uuid        not null references orders (id),
    status              text        not null check (status in ('CREATING', 'FAILED', 'MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY',
                                                               'DELIVERED', 'RTO', 'LOST', 'CANCELLED')),
    waybill             text unique,
    carrier_status      text,
    failure_reason      text,
    events              jsonb       not null default '[]',
    last_synced_at      timestamptz,
    shipped_at          timestamptz,
    out_for_delivery_at timestamptz,
    delivered_at        timestamptz,
    shipped_email_at    timestamptz,
    delivered_email_at  timestamptz,
    created_at          timestamptz not null default now(),
    updated_at          timestamptz not null default now()
);
create unique index shipments_live_order_uidx on shipments (order_id) where status not in ('FAILED', 'CANCELLED');
create index shipments_active_idx on shipments (status) where status in ('MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY');

create table pickup_requests (
    id                  uuid primary key default gen_random_uuid(),
    pickup_date         date        not null,
    pickup_time         time        not null,
    expected_count      int         not null check (expected_count > 0),
    delhivery_pickup_id text        not null,
    created_at          timestamptz not null default now()
);
