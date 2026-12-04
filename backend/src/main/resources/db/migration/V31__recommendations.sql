-- Recommendation outputs (small, rebuilt by jobs) and the training log.
create table product_similarity (
    product_id          uuid not null references products (id) on delete cascade,
    kind                text not null check (kind in ('SIMILAR', 'COMPLEMENT', 'ALSO_BOUGHT', 'LEARNED')),
    similar_product_id  uuid not null references products (id) on delete cascade,
    score               double precision not null,
    primary key (product_id, kind, similar_product_id)
);

-- "complete the look" picks the admin pinned on a product, in order
create table product_pairings (
    product_id         uuid not null references products (id) on delete cascade,
    paired_product_id  uuid not null references products (id) on delete cascade,
    sort_order         int not null,
    primary key (product_id, paired_product_id),
    check (product_id <> paired_product_id)
);

create table product_embeddings (
    product_id  uuid not null references products (id) on delete cascade,
    space       text not null check (space in ('CONTENT', 'LEARNED')),
    vector      real[] not null,
    primary key (product_id, space)
);

create table model_runs (
    id                  bigint generated always as identity primary key,
    started_at          timestamptz not null,
    finished_at         timestamptz,
    status              text not null check (status in ('RUNNING', 'PUBLISHED', 'KEPT', 'FAILED', 'SKIPPED')),
    actors              int,
    eligible_actors     int,
    interactions        int,
    baskets             int,
    input_mark          text,
    precision_learned   double precision,
    recall_learned      double precision,
    precision_baseline  double precision,
    recall_baseline     double precision,
    note                text
);

create index model_runs_started_idx on model_runs (started_at desc);
