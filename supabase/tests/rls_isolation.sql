-- Cross-tenant isolation tests. Run after all migrations. Any failure raises an exception
-- (psql -v ON_ERROR_STOP=1 then exits non-zero). Everything is rolled back at the end.
begin;

-- Fixtures (inserted as the superuser, i.e. like the service role).
insert into auth.users (id, email) values
  ('aaaaaaaa-0000-0000-0000-000000000001', 'a@example.test'),
  ('bbbbbbbb-0000-0000-0000-000000000002', 'b@example.test');

insert into public.minecraft_servers (id, owner_id, name) values
  ('a1000000-0000-0000-0000-000000000001', 'aaaaaaaa-0000-0000-0000-000000000001', 'A survival'),
  ('b1000000-0000-0000-0000-000000000002', 'bbbbbbbb-0000-0000-0000-000000000002', 'B creative');

insert into public.discord_guilds (id, owner_id, discord_guild_id, name) values
  ('a2000000-0000-0000-0000-000000000001', 'aaaaaaaa-0000-0000-0000-000000000001', '111111111111111111', 'A guild'),
  ('b2000000-0000-0000-0000-000000000002', 'bbbbbbbb-0000-0000-0000-000000000002', '222222222222222222', 'B guild');

insert into public.moderation_actions (guild_id, target_discord_id, action, reason) values
  ('a2000000-0000-0000-0000-000000000001', '333333333333333333', 'warn', 'A warn'),
  ('b2000000-0000-0000-0000-000000000002', '444444444444444444', 'ban',  'B ban');

insert into public.server_credentials (server_id, key_prefix, key_hash) values
  ('b1000000-0000-0000-0000-000000000002', 'mc_testprefix', 'hash');

insert into public.minecraft_players (server_id, mc_uuid, username) values
  ('a1000000-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', 'AlexA'),
  ('b1000000-0000-0000-0000-000000000002', '22222222-2222-2222-2222-222222222222', 'SteveB');
insert into public.linked_accounts (mc_uuid, mc_username, discord_user_id) values
  ('11111111-1111-1111-1111-111111111111', 'AlexA', '555555555555555555'),
  ('22222222-2222-2222-2222-222222222222', 'SteveB', '666666666666666666');

-- The signup trigger must have created profiles.
do $$ begin
  if (select count(*) from public.profiles) <> 2 then
    raise exception 'FAIL: signup trigger did not create profiles';
  end if;
end $$;

-- ===== Act as user A =====
select set_config('request.jwt.claim.sub', 'aaaaaaaa-0000-0000-0000-000000000001', true);
set local role authenticated;

do $$ begin
  if (select count(*) from public.minecraft_servers) <> 1 then
    raise exception 'FAIL: A should see exactly their own server';
  end if;
  if (select count(*) from public.discord_guilds) <> 1 then
    raise exception 'FAIL: A should see exactly their own guild';
  end if;
  if (select count(*) from public.moderation_actions) <> 1 then
    raise exception 'FAIL: A should see only their own moderation actions';
  end if;
  if (select count(*) from public.minecraft_players) <> 1 then
    raise exception 'FAIL: A should see only players of their own server';
  end if;
  if (select count(*) from public.linked_accounts) <> 1 then
    raise exception 'FAIL: A should see only links of players on their own server';
  end if;
  if (select count(*) from public.profiles) <> 1 then
    raise exception 'FAIL: A should see only their own profile';
  end if;
end $$;

-- A cannot create a server owned by B.
do $$ declare denied boolean := false; begin
  begin
    insert into public.minecraft_servers (owner_id, name)
    values ('bbbbbbbb-0000-0000-0000-000000000002', 'stolen');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A created a server for B'; end if;
end $$;

-- A cannot set their own discord_user_id (identity comes from verified OAuth only).
do $$ declare denied boolean := false; begin
  begin
    update public.profiles set discord_user_id = '999999999999999999'
    where id = 'aaaaaaaa-0000-0000-0000-000000000001';
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A set discord_user_id'; end if;
end $$;

-- A cannot touch B's server (silently affects zero rows) ...
do $$ declare n integer; begin
  update public.minecraft_servers set name = 'pwned'
  where id = 'b1000000-0000-0000-0000-000000000002';
  get diagnostics n = row_count;
  if n <> 0 then raise exception 'FAIL: A updated B''s server'; end if;
  delete from public.minecraft_servers where id = 'b1000000-0000-0000-0000-000000000002';
  get diagnostics n = row_count;
  if n <> 0 then raise exception 'FAIL: A deleted B''s server'; end if;
end $$;

-- ... cannot link their server to B's guild ...
do $$ declare denied boolean := false; begin
  begin
    insert into public.server_guild_links (server_id, guild_id)
    values ('a1000000-0000-0000-0000-000000000001', 'b2000000-0000-0000-0000-000000000002');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A linked their server to B''s guild'; end if;
end $$;

-- ... can link their own, and can create a bridge only over an existing link.
insert into public.server_guild_links (server_id, guild_id)
values ('a1000000-0000-0000-0000-000000000001', 'a2000000-0000-0000-0000-000000000001');
insert into public.chat_bridges (server_id, guild_id, discord_channel_id)
values ('a1000000-0000-0000-0000-000000000001', 'a2000000-0000-0000-0000-000000000001', '777777777777777777');

do $$ declare denied boolean := false; begin
  begin
    insert into public.chat_bridges (server_id, guild_id, discord_channel_id)
    values ('a1000000-0000-0000-0000-000000000001', 'b2000000-0000-0000-0000-000000000002', '888888888888888888');
  exception when insufficient_privilege or foreign_key_violation then denied := true; end;
  if not denied then raise exception 'FAIL: A created a bridge to B''s guild'; end if;
end $$;

-- A cannot read credentials or link codes, and cannot write community data.
do $$ declare denied boolean := false; begin
  begin perform 1 from public.server_credentials;
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A can read server_credentials'; end if;
  denied := false;
  begin perform 1 from public.link_codes;
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A can read link_codes'; end if;
  denied := false;
  begin
    insert into public.moderation_actions (guild_id, target_discord_id, action)
    values ('a2000000-0000-0000-0000-000000000001', '333333333333333333', 'ban');
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: A wrote moderation_actions directly'; end if;
end $$;

reset role;

-- ===== Anonymous users see nothing =====
set local role anon;
do $$ declare denied boolean := false; begin
  begin perform 1 from public.minecraft_servers;
  exception when insufficient_privilege then denied := true; end;
  if not denied then raise exception 'FAIL: anon can read minecraft_servers'; end if;
end $$;
reset role;

-- ===== Duplicate event protection =====
insert into public.server_events (server_id, event_id, event_type)
values ('a1000000-0000-0000-0000-000000000001', 'eeeeeeee-0000-0000-0000-000000000001', 'chat');
do $$ declare dup boolean := false; begin
  begin
    insert into public.server_events (server_id, event_id, event_type)
    values ('a1000000-0000-0000-0000-000000000001', 'eeeeeeee-0000-0000-0000-000000000001', 'chat');
  exception when unique_violation then dup := true; end;
  if not dup then raise exception 'FAIL: duplicate event accepted'; end if;
end $$;

-- ===== One live link code per value =====
insert into public.link_codes (server_id, mc_uuid, mc_username, code, expires_at)
values ('a1000000-0000-0000-0000-000000000001', '11111111-1111-1111-1111-111111111111', 'AlexA', '123456', now() + interval '5 minutes');
do $$ declare dup boolean := false; begin
  begin
    insert into public.link_codes (server_id, mc_uuid, mc_username, code, expires_at)
    values ('b1000000-0000-0000-0000-000000000002', '22222222-2222-2222-2222-222222222222', 'SteveB', '123456', now() + interval '5 minutes');
  exception when unique_violation then dup := true; end;
  if not dup then raise exception 'FAIL: two live link codes share a value'; end if;
end $$;

rollback;
\echo 'RLS isolation tests passed'
