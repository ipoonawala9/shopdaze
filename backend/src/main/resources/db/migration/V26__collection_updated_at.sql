-- When a collection last changed, so the admin's editor can refuse to overwrite someone else's change.
alter table collections add column updated_at timestamptz not null default now();
