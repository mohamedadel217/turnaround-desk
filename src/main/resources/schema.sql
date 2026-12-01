create table if not exists incidents (
    id uuid primary key,
    title varchar(120) not null,
    flight varchar(8) not null,
    airport varchar(3) not null,
    description varchar(1000) not null,
    severity varchar(10) not null check (severity in ('LOW', 'MEDIUM', 'HIGH')),
    status varchar(12) not null check (status in ('OPEN', 'IN_PROGRESS', 'RESOLVED')),
    revision integer not null check (revision >= 0),
    created_at timestamp with time zone not null,
    updated_at timestamp with time zone not null
);
create index if not exists incidents_updated on incidents(updated_at desc, id);
