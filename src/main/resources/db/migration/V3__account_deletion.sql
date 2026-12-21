-- Deleting an account (docs/account-deletion.md). What only points at the account follows it here, so that no service
-- has to remember every table that refers to users:
--   * what belongs to the account goes with it (ON DELETE CASCADE): its role links and its password-reset tokens;
--   * the audit columns of shared rows, and the uploader of a picture still used elsewhere, become null
--     (ON DELETE SET NULL): the row stays, without its author.
-- recipes.author_id and recipe_lists.owner_id keep their plain foreign key on purpose: recipes and lists are deleted
-- by the code, which also deletes their pictures' files, and if it ever forgot them the delete must fail rather than
-- lose a member's content silently.
-- Each foreign key is found by its table and column rather than by name: a development database built before Flyway
-- can name it differently from V1 (docs/database-migrations.md), and one dropped by name would then fail, or leave
-- the old restrictive key next to the new one. The new keys are named fk_<table>_<column>.

do $$
declare
    target record;
    existing record;
begin
    for target in
        select * from (values
            ('user_roles',            'user_id',        'cascade'),
            ('password_reset_tokens', 'user_id',        'cascade'),
            ('media',                 'uploaded_by_id', 'set null'),
            ('recipes',               'updated_by_id',  'set null'),
            ('categories',            'created_by_id',  'set null'),
            ('categories',            'updated_by_id',  'set null'),
            ('ingredients',           'created_by_id',  'set null'),
            ('ingredients',           'updated_by_id',  'set null'),
            ('tags',                  'created_by_id',  'set null'),
            ('tags',                  'updated_by_id',  'set null'),
            ('units',                 'created_by_id',  'set null'),
            ('units',                 'updated_by_id',  'set null')
        ) as t(table_name, column_name, on_delete)
    loop
        for existing in
            select c.conname
            from pg_constraint c
            join pg_attribute a on a.attrelid = c.conrelid and a.attnum = any (c.conkey)
            where c.contype = 'f'
              and c.conrelid = target.table_name::regclass
              and c.confrelid = 'users'::regclass
              and a.attname = target.column_name
        loop
            execute format('alter table %I drop constraint %I', target.table_name, existing.conname);
        end loop;
        execute format('alter table %I add constraint %I foreign key (%I) references users on delete %s',
                       target.table_name, 'fk_' || target.table_name || '_' || target.column_name,
                       target.column_name, target.on_delete);
    end loop;
end
$$;
