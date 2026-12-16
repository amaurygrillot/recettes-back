-- New accounts wait for an administrator's approval before they can log in (docs/account-approval.md).
-- Null means waiting. Every account that exists already was let in when it registered, so it is approved now.
alter table users add column approved_at timestamp(6) with time zone;
update users set approved_at = now();
