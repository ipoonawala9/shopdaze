create table users (
    id                 uuid primary key default gen_random_uuid(),
    email              text        not null unique check (email = lower(email)),
    password_hash      text        not null,
    full_name          text        not null,
    phone              text,
    role               text        not null default 'CUSTOMER' check (role in ('CUSTOMER', 'ADMIN')),
    status             text        not null default 'ACTIVE' check (status in ('ACTIVE', 'DISABLED')),
    email_verified_at  timestamptz,
    failed_login_count int         not null default 0,
    locked_until       timestamptz,
    totp_secret_enc    bytea,
    mfa_enabled        boolean     not null default false,
    created_at         timestamptz not null default now(),
    deleted_at         timestamptz
);

create table auth_tokens (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid        not null references users (id) on delete cascade,
    type       text        not null check (type in ('VERIFY_EMAIL', 'RESET_PASSWORD')),
    token_hash text        not null unique check (length(token_hash) = 64),
    expires_at timestamptz not null,
    used_at    timestamptz,
    created_at timestamptz not null default now()
);
create index auth_tokens_user_type_idx on auth_tokens (user_id, type);

create table addresses (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid        not null references users (id) on delete cascade,
    name       text        not null,
    phone      text        not null,
    line1      text        not null,
    line2      text,
    city       text        not null,
    state      text        not null,
    pincode    text        not null check (pincode ~ '^[1-9][0-9]{5}$'),
    is_default boolean     not null default false,
    created_at timestamptz not null default now()
);
create index addresses_user_idx on addresses (user_id);
