create table audit_log (
    id            bigint generated always as identity primary key,
    admin_user_id uuid references users (id),
    action        text        not null,
    entity        text        not null,
    entity_id     text,
    before        jsonb,
    after         jsonb,
    ip            text,
    user_agent    text,
    created_at    timestamptz not null default now()
);

create index audit_log_created_idx on audit_log (created_at desc);
create index audit_log_admin_idx on audit_log (admin_user_id, created_at desc);
create index audit_log_entity_idx on audit_log (entity, entity_id);

create function audit_log_append_only() returns trigger as $$
begin
    raise exception 'audit_log is append-only';
end;
$$ language plpgsql;

create trigger audit_log_no_update_delete
    before update or delete on audit_log
    for each row execute function audit_log_append_only();

create trigger audit_log_no_truncate
    before truncate on audit_log
    for each statement execute function audit_log_append_only();
