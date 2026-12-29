-- When an account was given a role, and by which administrator (docs/admin-role.md). Null for the roles given at the
-- registration or by hand in SQL; the second becomes null as well when that administrator's account is deleted.
alter table user_roles add column granted_at timestamp(6) with time zone;
alter table user_roles add column granted_by_id varchar(255);
alter table user_roles add constraint fk_user_roles_granted_by_id
    foreign key (granted_by_id) references users on delete set null;

-- A role is held once: two administrators naming the same person at the same moment must not make two rows. Nothing
-- prevented duplicates before, and they meant nothing.
delete from user_roles later using user_roles earlier
where later.user_id = earlier.user_id and later.role_id = earlier.role_id and later.id > earlier.id;
alter table user_roles add constraint uk_user_roles_user_id_role_id unique (user_id, role_id);
