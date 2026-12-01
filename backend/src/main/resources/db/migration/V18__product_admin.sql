alter table products add column first_published_at timestamptz;
update products set first_published_at = created_at where status = 'ACTIVE';
