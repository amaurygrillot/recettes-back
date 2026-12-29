-- When an administrator hid the recipe, null while anyone can read it (docs/hidden-recipes.md). The index is for the few
-- that are hidden.
alter table recipes add column hidden_at timestamp(6) with time zone;
create index idx_recipes_hidden_at on recipes (hidden_at) where hidden_at is not null;
