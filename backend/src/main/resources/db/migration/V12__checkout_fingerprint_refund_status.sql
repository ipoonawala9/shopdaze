-- What an order was placed for (bag lines, address, delivery, packaging name). A retried checkout
-- with the same idempotency key must match it, or the old order is cancelled and a new one made.
alter table orders add column checkout_fingerprint text;

-- Refunds are recorded as PENDING inside the deciding transaction, so a failed Razorpay call is
-- retried on the next delivery instead of being forgotten. One refund per payment.
alter table refunds add column status text not null default 'SUCCEEDED' check (status in ('PENDING', 'SUCCEEDED'));
create unique index refunds_payment_uidx on refunds (razorpay_payment_id);
create index refunds_order_idx on refunds (order_id);
