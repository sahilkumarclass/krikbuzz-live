-- Provider fixtures have no generated innings, players or delivery sequence.
-- Share only the chat identity with the historical simulation database.
create table match_channels (
    id varchar(40) primary key,
    source varchar(16) not null
);
insert into match_channels select id, 'legacy' from matches;
alter table chat_messages drop constraint chat_messages_match_id_fkey;
alter table chat_messages add constraint chat_channel_fk foreign key (match_id) references match_channels(id);

-- Store only the public match data, never the provider envelope (it echoes the secret).
create table cricket_cache (
    cache_key varchar(64) primary key,
    payload text not null,
    fetched_at timestamptz not null
);
create table cricket_requests (
    requested_at timestamptz not null default now(),
    cache_key varchar(64) not null,
    cost int not null
);
create index cricket_requests_time on cricket_requests(requested_at);
create table cricket_budget (
    id int primary key,
    remaining int,
    reported_on date
);
insert into cricket_budget(id) values (1);
