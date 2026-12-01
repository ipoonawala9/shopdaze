-- Up to three customer photos per exchange request: [{"publicId": "...", "url": "..."}]
alter table exchange_requests add column photos jsonb not null default '[]';
