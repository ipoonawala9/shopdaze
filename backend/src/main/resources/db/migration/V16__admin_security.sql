alter table users
    add column lock_level int not null default 0,
    add column totp_last_step bigint;

create table admin_recovery_codes (
    id         uuid primary key default gen_random_uuid(),
    user_id    uuid not null references users (id) on delete cascade,
    code_hash  text not null check (length(code_hash) = 64),
    used_at    timestamptz,
    created_at timestamptz not null default now()
);
create index admin_recovery_codes_user_idx on admin_recovery_codes (user_id);

create table admin_tokens (
    id          uuid primary key default gen_random_uuid(),
    type        text not null check (type in ('INVITE', 'ENROL')),
    email       text not null check (email = lower(email)),
    user_id     uuid references users (id) on delete cascade,
    invited_by  uuid references users (id),
    token_hash  text not null unique check (length(token_hash) = 64),
    expires_at  timestamptz not null,
    used_at     timestamptz,
    revoked_at  timestamptz,
    created_at  timestamptz not null default now()
);

create table admin_devices (
    id            uuid primary key default gen_random_uuid(),
    user_id       uuid not null references users (id) on delete cascade,
    device_hash   text not null,
    user_agent    text,
    first_seen_at timestamptz not null default now(),
    last_seen_at  timestamptz not null default now(),
    unique (user_id, device_hash)
);
