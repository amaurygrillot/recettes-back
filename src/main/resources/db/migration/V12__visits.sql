-- How many people came each day, for the site and for each recipe (docs/visits.md). Totals only: who came is never
-- written anywhere. The figures of a recipe go with it.
create table site_visits (
    day date not null primary key,
    visits integer not null
);

create table recipe_visits (
    recipe_id varchar(255) not null references recipes (id) on delete cascade,
    day date not null,
    visits integer not null,
    primary key (recipe_id, day)
);
create index idx_recipe_visits_day on recipe_visits (day);
