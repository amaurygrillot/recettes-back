-- The journal of what administrators do (docs/admin-actions.md): who, what, on what, when, and whether it worked.
-- Kept a year (docs/data-retention.md); no route changes or deletes a row.
-- It names people and recipes by id only, and the reading joins the names back while they exist: deleting an account
-- therefore erases its name from the journal without touching a row. That is why neither actor_id nor target_id is a
-- foreign key: a row outlives what it speaks of. target_label is only for the shared vocabulary (a category, a tag, a
-- unit, an ingredient), whose name is nobody's personal data and would otherwise be lost with the row.
-- scope keeps the actions of the site apart from those of the operations console, which administrators never see.
create table admin_actions (
    id varchar(255) not null,
    occurred_at timestamp(6) with time zone not null,
    scope varchar(10) not null,
    action_type varchar(50) not null,
    outcome varchar(10) not null,
    actor_id varchar(255) not null,
    target_id varchar(255),
    target_label text,
    constraint pk_admin_actions primary key (id),
    constraint ck_admin_actions_scope check (scope in ('SITE', 'CONSOLE')),
    constraint ck_admin_actions_outcome check (outcome in ('SUCCESS', 'FAILURE'))
);

create index idx_admin_actions_scope_occurred_at on admin_actions (scope, occurred_at desc);
create index idx_admin_actions_occurred_at on admin_actions (occurred_at);
