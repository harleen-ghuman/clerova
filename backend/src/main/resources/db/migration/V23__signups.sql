-- Every new account, kept from the moment it is created, so where someone came
-- from (and which side, trucking or property management) is known even when
-- they never finish setting up their workspace.
create table signups (
    user_id uuid primary key,
    email varchar(320),
    full_name varchar(255),
    source varchar(100),
    industry varchar(40),
    country varchar(2),
    created_at timestamp with time zone not null,
    workspace_created_at timestamp with time zone
);
