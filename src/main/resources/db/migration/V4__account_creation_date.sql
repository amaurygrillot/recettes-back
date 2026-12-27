-- When an account was created, which the purge of accounts left waiting for approval counts from (docs/data-retention.md).
-- The application stamps it (JPA auditing, from its Clock); the default only serves an insert made without it, such as
-- a build from before this migration running against the same development database.
-- The real date of the accounts that exist already was never recorded: an approved one takes its approval date (itself
-- the date of V2 for the oldest), a waiting one the date of this migration, so that it gets the whole waiting period
-- from now on rather than being purged by the first run.
alter table users add column created_at timestamp(6) with time zone default now();
update users set created_at = coalesce(approved_at, now());
alter table users alter column created_at set not null;
