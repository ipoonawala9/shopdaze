-- Admin notes on an order: append-only, newest last.
create table order_notes (
    id         uuid primary key default gen_random_uuid(),
    order_id   uuid        not null references orders (id),
    author_id  uuid        not null references users (id),
    body       text        not null,
    created_at timestamptz not null default now()
);
create index order_notes_order_idx on order_notes (order_id, created_at);

-- Manual refunds from the admin: several per payment (partial refunds), up to the captured amount. Plan 2's
-- one-refund-per-payment rule stays for automatic refunds only. FAILED is a refund Razorpay refused (or one an
-- admin settled as not made); it no longer counts against what can be refunded. restock records the admin's
-- choice so settling a pending refund later applies it.
alter table refunds
    add column kind       text    not null default 'AUTO' check (kind in ('AUTO', 'MANUAL')),
    add column created_by uuid references users (id),
    add column restock    boolean not null default false;
alter table refunds drop constraint refunds_status_check;
alter table refunds add constraint refunds_status_check check (status in ('PENDING', 'SUCCEEDED', 'FAILED'));
drop index refunds_payment_uidx;
create unique index refunds_auto_payment_uidx on refunds (razorpay_payment_id) where kind = 'AUTO';
-- Belt and braces behind the order row lock: at most one manual refund waiting on Razorpay per payment.
create unique index refunds_manual_pending_uidx on refunds (razorpay_payment_id) where kind = 'MANUAL' and status = 'PENDING';

create index orders_status_created_idx on orders (status, created_at desc);
