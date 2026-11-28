-- Double-entry ledger schema.
-- Balances are stored in minor units (cents) as BIGINT to avoid floating point errors.

create table account (
    id          uuid primary key,
    owner_name  varchar(120) not null,
    currency    varchar(3)   not null,
    type        varchar(16)  not null,
    balance     bigint       not null default 0,
    version     bigint       not null default 0,
    created_at  timestamptz  not null,
    -- customer accounts can never be overdrawn; system (funding) accounts can
    constraint customer_non_negative check (type <> 'CUSTOMER' or balance >= 0)
);

create table transfer (
    id                     uuid primary key,
    idempotency_key        varchar(100) not null,
    request_hash           varchar(64)  not null,
    source_account_id      uuid         not null references account (id),
    destination_account_id uuid         not null references account (id),
    amount                 bigint       not null check (amount > 0),
    currency               varchar(3)   not null,
    description            varchar(140),
    status                 varchar(16)  not null,
    failure_reason         varchar(200),
    created_at             timestamptz  not null,
    constraint transfer_idempotency_key_uk unique (idempotency_key),
    constraint transfer_distinct_accounts check (source_account_id <> destination_account_id)
);

create index transfer_source_idx on transfer (source_account_id, created_at desc);
create index transfer_destination_idx on transfer (destination_account_id, created_at desc);

create table ledger_entry (
    id            uuid primary key,
    transfer_id   uuid        not null references transfer (id),
    account_id    uuid        not null references account (id),
    direction     varchar(6)  not null check (direction in ('DEBIT', 'CREDIT')),
    amount        bigint      not null check (amount > 0),
    balance_after bigint      not null,
    created_at    timestamptz not null
);

create index ledger_entry_account_idx on ledger_entry (account_id, created_at desc);
create index ledger_entry_transfer_idx on ledger_entry (transfer_id);

-- Transactional outbox: written in the same DB transaction as the transfer,
-- relayed to Kafka asynchronously by OutboxPublisher.
create table outbox_event (
    id             uuid primary key,
    aggregate_type varchar(32) not null,
    aggregate_id   uuid        not null,
    event_type     varchar(64) not null,
    payload        text        not null,
    created_at     timestamptz not null,
    published_at   timestamptz
);

create index outbox_unpublished_idx on outbox_event (created_at) where published_at is null;

-- One system funding account per supported currency. Deposits are modelled as
-- transfers out of these accounts, so the sum of all balances per currency is always zero.
insert into account (id, owner_name, currency, type, balance, version, created_at) values
    ('00000000-0000-0000-0000-000000000840', 'External Funding (USD)', 'USD', 'SYSTEM', 0, 0, now()),
    ('00000000-0000-0000-0000-000000000978', 'External Funding (EUR)', 'EUR', 'SYSTEM', 0, 0, now()),
    ('00000000-0000-0000-0000-000000000826', 'External Funding (GBP)', 'GBP', 'SYSTEM', 0, 0, now());
