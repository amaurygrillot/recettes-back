-- The second factor of an account (docs/two-factor.md). A row exists only while it is active: nothing is stored for a
-- setup that was not finished. All of it goes with the account.
create table two_factor (
    user_id varchar(255) not null,
    -- AES-256-GCM, the key being outside the database (TWO_FACTOR_ENCRYPTION_KEY).
    encrypted_secret varchar(255) not null,
    activated_at timestamp(6) with time zone not null,
    -- The 30-second step of the last code accepted: that code, and any before it, is refused from then on.
    last_used_step bigint not null,
    constraint pk_two_factor primary key (user_id),
    constraint fk_two_factor_user_id foreign key (user_id) references users on delete cascade
);

-- One row per recovery code not used yet: using one deletes it. Only a keyed hash is stored.
create table two_factor_recovery_codes (
    id varchar(255) not null,
    user_id varchar(255) not null,
    code_hash varchar(64) not null,
    constraint pk_two_factor_recovery_codes primary key (id),
    constraint uk_two_factor_recovery_codes unique (user_id, code_hash),
    constraint fk_two_factor_recovery_codes_user_id foreign key (user_id) references users on delete cascade
);

-- The administration space, opened by a code for one login (the id is the token's) and closed by 15 idle minutes.
create table admin_sessions (
    token_id varchar(255) not null,
    user_id varchar(255) not null,
    last_activity_at timestamp(6) with time zone not null,
    constraint pk_admin_sessions primary key (token_id),
    constraint fk_admin_sessions_user_id foreign key (user_id) references users on delete cascade
);

create index idx_admin_sessions_user_id on admin_sessions (user_id);
create index idx_admin_sessions_last_activity_at on admin_sessions (last_activity_at);
