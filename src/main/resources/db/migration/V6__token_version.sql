-- The version of an account's tokens (security audit SEC-010, docs/token-revocation.md). A token carries the value it
-- was issued with, and is refused once the account's is higher: a password change, a reset or « log out everywhere »
-- raise it, and so end every session opened before. 0 for every existing account, which is what a token issued before
-- this column counts as.
alter table users add column token_version integer not null default 0;
