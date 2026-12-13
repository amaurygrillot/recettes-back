-- The schema as it stood when Flyway took over (December 2026): what Hibernate's ddl-auto=update had built until then,
-- generated from the entities and aligned on the databases it built (the same constraint names, the same primary key
-- column order), so that a later migration finds the same names everywhere.
-- Never edit this file once released: a change to the schema is a new V<n>__<what>.sql. See docs/database-migrations.md.
-- Spring Session's tables are not here: spring.session.jdbc.initialize-schema creates them itself.

create table categories (
    category_type varchar(4) not null check ((category_type in ('MAIN','SUB'))),
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    created_by_id varchar(255),
    id varchar(255) not null,
    name varchar(255) not null,
    normalized_name varchar(255) not null,
    updated_by_id varchar(255),
    primary key (id),
    constraint uksiv56928664cqq6hrrhorm02k unique (normalized_name)
);

create table categories_relation (
    category_id varchar(255) not null,
    parent_category_id varchar(255) not null,
    primary key (category_id)
);

create table ingredients (
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    created_by_id varchar(255),
    icon_media_id varchar(255),
    id varchar(255) not null,
    name varchar(255) not null,
    normalized_name varchar(255) not null,
    updated_by_id varchar(255),
    primary key (id),
    constraint uk81wnqb52pw0w2t1nmq4eq1b1r unique (normalized_name)
);

create table media (
    height integer not null,
    width integer not null,
    media_type varchar(5) not null check ((media_type in ('PHOTO'))),
    created_at timestamp(6) with time zone not null,
    size_bytes bigint not null,
    checksum_sha256 varchar(64) not null,
    content_type varchar(255) not null,
    id varchar(255) not null,
    storage_key varchar(255) not null,
    thumbnail_storage_key varchar(255) not null,
    uploaded_by_id varchar(255),
    primary key (id),
    constraint uko9oqjjqpr717iw2tqrac0wjph unique (storage_key),
    constraint ukrt9pnf0tkim56qijhfqvnmrn4 unique (thumbnail_storage_key)
);

create table password_reset_tokens (
    created_at timestamp(6) with time zone not null,
    expires_at timestamp(6) with time zone not null,
    id varchar(255) not null,
    token_hash varchar(255) not null,
    user_id varchar(255) not null,
    primary key (id),
    constraint ukajre85ybxavf1tt4omkrs5p6g unique (token_hash)
);

create table recipe_categories (
    category_id varchar(255) not null,
    recipe_id varchar(255) not null,
    primary key (recipe_id, category_id)
);

create table recipe_cover_pictures (
    position integer not null,
    alt_text varchar(255),
    id varchar(255) not null,
    media_id varchar(255) not null,
    recipe_id varchar(255) not null,
    primary key (id),
    constraint uk_recipe_cover_pictures_position unique (recipe_id, position)
);

create table recipe_ingredient_groups (
    position integer not null,
    id varchar(255) not null,
    recipe_id varchar(255) not null,
    title varchar(255),
    primary key (id),
    constraint uk_recipe_ingredient_groups_position unique (recipe_id, position)
);

create table recipe_ingredients (
    position integer not null,
    quantity numeric(10,3),
    group_id varchar(255) not null,
    id varchar(255) not null,
    ingredient_id varchar(255) not null,
    note varchar(255),
    unit_id varchar(255),
    primary key (id),
    constraint uk_recipe_ingredients_position unique (group_id, position)
);

create table recipe_introductions (
    recipe_id varchar(255) not null,
    text text not null,
    primary key (recipe_id)
);

create table recipe_list_entries (
    added_at timestamp(6) with time zone not null,
    list_id varchar(255) not null,
    recipe_id varchar(255) not null,
    primary key (list_id, recipe_id)
);

create table recipe_lists (
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    emoji varchar(32) not null,
    name varchar(100) not null,
    normalized_name varchar(300) not null,
    cover_media_id varchar(255),
    id varchar(255) not null,
    owner_id varchar(255) not null,
    primary key (id),
    constraint uk_recipe_lists_owner_normalized_name unique (owner_id, normalized_name),
    constraint uk_recipe_lists_cover_media unique (cover_media_id)
);

create table recipe_step_pictures (
    position integer not null,
    alt_text varchar(255),
    id varchar(255) not null,
    media_id varchar(255) not null,
    step_id varchar(255) not null,
    primary key (id),
    constraint uk_recipe_step_pictures_position unique (step_id, position)
);

create table recipe_steps (
    position integer not null,
    id varchar(255) not null,
    instruction text not null,
    recipe_id varchar(255) not null,
    primary key (id),
    constraint uk_recipe_steps_position unique (recipe_id, position)
);

create table recipe_tags (
    recipe_id varchar(255) not null,
    tag_id varchar(255) not null,
    primary key (recipe_id, tag_id)
);

create table recipes (
    yield_quantity integer,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    yield_label varchar(30),
    author_id varchar(255) not null,
    id varchar(255) not null,
    recommendations text,
    title varchar(255) not null,
    updated_by_id varchar(255),
    primary key (id)
);

create table roles (
    id varchar(255) not null,
    name varchar(255) not null,
    primary key (id)
);

create table tags (
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    created_by_id varchar(255),
    id varchar(255) not null,
    name varchar(255) not null,
    normalized_name varchar(255) not null,
    updated_by_id varchar(255),
    primary key (id),
    constraint ukag3kehh4oc9vxpwi5kdds9nhd unique (normalized_name)
);

create table units (
    hidden boolean not null default false not null,
    created_at timestamp(6) with time zone not null,
    updated_at timestamp(6) with time zone not null,
    abbreviation varchar(255),
    created_by_id varchar(255),
    id varchar(255) not null,
    name varchar(255) not null,
    normalized_name varchar(255) not null,
    updated_by_id varchar(255),
    primary key (id),
    constraint uki95ays8ndrwqsgnay2ms63311 unique (normalized_name)
);

create table user_roles (
    id varchar(255) not null,
    role_id varchar(255) not null,
    user_id varchar(255) not null,
    primary key (id)
);

create table users (
    enabled boolean not null,
    email varchar(255) not null,
    firstname varchar(255),
    id varchar(255) not null,
    lastname varchar(255),
    password varchar(255) not null,
    username varchar(255) not null,
    primary key (id),
    constraint uk6dotkott2kjsp8vw4d0m25fb7 unique (email),
    constraint ukr43af9ap4edm43mmtq01oddj6 unique (username)
);

create index idx_categories_category_type
    on categories (category_type);

create index idx_categories_relation_parent
    on categories_relation (parent_category_id);

create index idx_ingredients_icon_media_id
    on ingredients (icon_media_id);

create index idx_media_created_at
    on media (created_at);

create index idx_recipe_categories_category_id
    on recipe_categories (category_id);

create index idx_recipe_cover_pictures_media_id
    on recipe_cover_pictures (media_id);

create index idx_recipe_ingredients_ingredient_id
    on recipe_ingredients (ingredient_id);

create index idx_recipe_ingredients_unit_id
    on recipe_ingredients (unit_id);

create index idx_recipe_list_entries_recipe_id
    on recipe_list_entries (recipe_id);

create index idx_recipe_step_pictures_media_id
    on recipe_step_pictures (media_id);

create index idx_recipe_tags_tag_id
    on recipe_tags (tag_id);

create index idx_recipes_author_id
    on recipes (author_id);

create index idx_recipes_created_at
    on recipes (created_at);

alter table categories
    add constraint FKb07hhhlceyn1pkhlw2xb99par
    foreign key (created_by_id)
    references users;

alter table categories
    add constraint FK73a3wvxd29tadruahdvn00ljv
    foreign key (updated_by_id)
    references users;

alter table categories_relation
    add constraint FKsrayylcwe4476j15qbslfsm4a
    foreign key (parent_category_id)
    references categories;

alter table categories_relation
    add constraint FKonh6eb16scv6girntrfqi7e3a
    foreign key (category_id)
    references categories;

alter table ingredients
    add constraint FK4ir8fexqrtv90v34h69vyg3cl
    foreign key (created_by_id)
    references users;

alter table ingredients
    add constraint FKf6eihonu253hshdros77d7lrv
    foreign key (updated_by_id)
    references users;

alter table ingredients
    add constraint FKl5r3vdaelcquei79nwx4phvht
    foreign key (icon_media_id)
    references media;

alter table media
    add constraint FKgopxpipshiph1ybk5qabv2fij
    foreign key (uploaded_by_id)
    references users;

alter table password_reset_tokens
    add constraint FKk3ndxg5xp6v7wd4gjyusp15gq
    foreign key (user_id)
    references users;

alter table recipe_categories
    add constraint FKl4gklbf4tpxuk41fp77pgd28l
    foreign key (category_id)
    references categories;

alter table recipe_categories
    add constraint FK3w4m6a9qnpwjgknvss7amxhjd
    foreign key (recipe_id)
    references recipes;

alter table recipe_cover_pictures
    add constraint FKh03puj7vlesmn24tcigpipxth
    foreign key (media_id)
    references media;

alter table recipe_cover_pictures
    add constraint FKh4443ajikeqoosqu1053hvl2s
    foreign key (recipe_id)
    references recipes;

alter table recipe_ingredient_groups
    add constraint FK7n5eq74f64g6lrkatpovd4at5
    foreign key (recipe_id)
    references recipes;

alter table recipe_ingredients
    add constraint FK8wq3h0kri1fvbmc7ifkox49he
    foreign key (group_id)
    references recipe_ingredient_groups;

alter table recipe_ingredients
    add constraint FKgukrw6na9f61kb8djkkuvyxy8
    foreign key (ingredient_id)
    references ingredients;

alter table recipe_ingredients
    add constraint FK9bk1tkxfum0ufh3foxug8yahm
    foreign key (unit_id)
    references units;

alter table recipe_introductions
    add constraint FKjswdlw0k1k2uib0wmmirr4oke
    foreign key (recipe_id)
    references recipes;

alter table recipe_list_entries
    add constraint FK4roma2w2sij0bir0v7cyjxaep
    foreign key (list_id)
    references recipe_lists
    on delete cascade;

alter table recipe_list_entries
    add constraint FKapy34ct18u5davi3ii4sdnajm
    foreign key (recipe_id)
    references recipes
    on delete cascade;

alter table recipe_lists
    add constraint FKcrrrdc6mdnpu0hdwnn7ihjfof
    foreign key (cover_media_id)
    references media;

alter table recipe_lists
    add constraint FKosfiuaq5aq9k3i3plitqpnfpf
    foreign key (owner_id)
    references users;

alter table recipe_step_pictures
    add constraint FKiytqeeok66ol23tdv0p7vbi2w
    foreign key (media_id)
    references media;

alter table recipe_step_pictures
    add constraint FKar7u6xj8mwx8oyvxn5oqu11dx
    foreign key (step_id)
    references recipe_steps;

alter table recipe_steps
    add constraint FKof4i3g3aiwgro5ykaf1j28iw1
    foreign key (recipe_id)
    references recipes;

alter table recipe_tags
    add constraint FKebfy96fo2pv9onnlfbderqyfm
    foreign key (tag_id)
    references tags;

alter table recipe_tags
    add constraint FKoqq73b50aa11i89asflll1rp5
    foreign key (recipe_id)
    references recipes;

alter table recipes
    add constraint FKhcd6j9baovkdrh8gu9my8lco5
    foreign key (author_id)
    references users;

alter table recipes
    add constraint FK9ve91rr19q7cr52h361bjhjmf
    foreign key (updated_by_id)
    references users;

alter table tags
    add constraint FKsurdh403tdu957uqwwj8vs1l4
    foreign key (created_by_id)
    references users;

alter table tags
    add constraint FKe8j7ispp1d7bcqwdq6g4xf7kn
    foreign key (updated_by_id)
    references users;

alter table units
    add constraint FK3a4vpo1ywp1f20drbax221bno
    foreign key (created_by_id)
    references users;

alter table units
    add constraint FKccuoo2hab7vy64loouxxhnnem
    foreign key (updated_by_id)
    references users;

alter table user_roles
    add constraint FKh8ciramu9cc9q3qcqiv4ue8a6
    foreign key (role_id)
    references roles;

alter table user_roles
    add constraint FKhfh9dx7w3ubf1co1vdev94g3f
    foreign key (user_id)
    references users;
