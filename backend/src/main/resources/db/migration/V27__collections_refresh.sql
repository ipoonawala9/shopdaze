-- The next drop, shown as coming soon until the shop launches it from the console.
insert into collections (slug, name, state, teaser, sort_order)
values ('christmas', 'christmas', 'COMING_SOON', 'coming soon', 10)
on conflict (slug) do nothing;

update collections set banner_url = '/lifestyle/group-1.webp' where slug = 'whats-on-the-menu' and banner_url is null;
