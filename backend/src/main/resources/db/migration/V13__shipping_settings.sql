-- Delhivery live rates and shipments need the pickup origin, the warehouse name registered with
-- Delhivery, a return address for exchanges, and the mailer size. Set the first three by SQL until
-- Plan 4's settings screen exists (see README → Delhivery).
update site_settings
set value = value || '{"originPincode": null, "pickupLocation": null, "returnAddress": null, "packageLengthCm": 30, "packageBreadthCm": 25, "packageHeightCm": 5}'::jsonb,
    updated_at = now()
where key = 'shipping';
