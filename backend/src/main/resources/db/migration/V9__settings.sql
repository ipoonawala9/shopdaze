create table site_settings (
    key        text primary key check (key ~ '^[a-z0-9-]+$'),
    value      jsonb       not null,
    updated_at timestamptz not null default now()
);

-- Flat delivery fees are placeholders until Delhivery live rates (Plan 3). Confirm with the client.
insert into site_settings (key, value) values
    ('shipping', '{"standardFeePaise": 9900, "expressFeePaise": 19900, "freeShippingThresholdPaise": null, "markupPaise": 0}'),
    ('business', '{"legalName": "Dazé", "registeredAddress": null, "gstEnabled": false, "gstin": null}');
