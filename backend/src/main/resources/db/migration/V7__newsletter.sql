create table newsletter_subscribers (
    id         uuid primary key default gen_random_uuid(),
    email      text        not null unique check (email = lower(email)),
    consent_at timestamptz not null,
    created_at timestamptz not null default now()
);
