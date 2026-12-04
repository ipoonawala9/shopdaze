-- Browsing events for recommendations. Only stored with "accept all" cookie consent; no PII.
create table events (
    id          bigint generated always as identity primary key,
    user_id     uuid references users (id) on delete cascade,
    anon_id     uuid,
    type        text not null check (type in ('VIEW', 'ADD_TO_CART')),
    product_id  uuid not null references products (id) on delete cascade,
    created_at  timestamptz not null default now(),
    check (user_id is not null or anon_id is not null)
);

create index events_created_idx on events (created_at);
create index events_user_idx on events (user_id, created_at desc) where user_id is not null;
create index events_anon_idx on events (anon_id, created_at desc) where anon_id is not null;
create index events_product_idx on events (product_id);
