-- What an administrator sees of a member's account (docs/members.md).
-- The day, not the moment, of the last login: enough to tell an account that is used from one that is not, and it does
-- not say when someone is at their screen. Null until they next log in.
alter table users add column last_login_on date;

-- When an administrator turned off a second factor whose phone was lost, for the account page to say so. Null again once
-- another one is set up.
alter table users add column two_factor_reset_at timestamp(6) with time zone;
