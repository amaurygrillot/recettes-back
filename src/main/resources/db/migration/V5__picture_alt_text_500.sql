-- A picture's alternative text may be 500 characters, as the contract and the recipe editor have always said; the
-- columns held 255, so a text of 256 to 500 characters passed validation and failed at the insert with a 500
-- (security audit SEC-015). Widening a varchar keeps every row as it is.
alter table recipe_cover_pictures alter column alt_text type varchar(500);
alter table recipe_step_pictures alter column alt_text type varchar(500);
