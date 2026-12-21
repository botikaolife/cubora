-- Minecord initial schema
-- Multi-tenant: every resource belongs to a user (profiles.id = auth.users.id).
-- Dashboard users reach data through Row Level Security as the `authenticated` role.
-- The backend and bot use the service role (bypasses RLS) and are the only writers
-- of operational data (players, moderation, leveling, economy, logs, ...).
-- NEVER expose the service-role key to the browser.


-- ---------------------------------------------------------------- types
create type public.moderation_action_type as enum
  ('warn', 'mute', 'unmute', 'kick', 'ban', 'unban', 'softban', 'massban');
create type public.ticket_status as enum ('open', 'closed');

-- ---------------------------------------------------------------- helpers
create function public.set_updated_at() returns trigger
language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

-- ---------------------------------------------------------------- profiles
create table public.profiles (
  id              uuid primary key references auth.users (id) on delete cascade,
  display_name    text,
  avatar_url      text,
  -- Set only by the backend after verifying Discord OAuth. Users cannot write it (see grants).
  discord_user_id text unique check (discord_user_id is null or discord_user_id ~ '^[0-9]{15,20}$'),
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now()
);
create trigger profiles_updated before update on public.profiles
  for each row execute function public.set_updated_at();

create function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (id, display_name, avatar_url)
  values (new.id,
          coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name'),
          new.raw_user_meta_data ->> 'avatar_url')
  on conflict (id) do nothing;
  return new;
end;
$$;
create trigger on_auth_user_created after insert on auth.users
  for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------- servers & guilds
create table public.minecraft_servers (
  id             uuid primary key default gen_random_uuid(),
  owner_id       uuid not null references public.profiles (id) on delete cascade,
  name           text not null check (char_length(name) between 1 and 64),
  status         text not null default 'offline' check (status in ('online', 'offline')),
  last_seen_at   timestamptz,
  server_software text,
  mc_version     text,
  plugin_version text,
  created_at     timestamptz not null default now(),
  updated_at     timestamptz not null default now()
);
create index minecraft_servers_owner_idx on public.minecraft_servers (owner_id);
create trigger minecraft_servers_updated before update on public.minecraft_servers
  for each row execute function public.set_updated_at();

create table public.discord_guilds (
  id            uuid primary key default gen_random_uuid(),
  owner_id      uuid not null references public.profiles (id) on delete cascade,
  discord_guild_id text not null unique check (discord_guild_id ~ '^[0-9]{15,20}$'),
  name          text not null,
  icon_url      text,
  bot_installed boolean not null default false,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now()
);
create index discord_guilds_owner_idx on public.discord_guilds (owner_id);
create trigger discord_guilds_updated before update on public.discord_guilds
  for each row execute function public.set_updated_at();

-- Ownership helpers. SECURITY DEFINER so policies on child tables can check the parent
-- without recursive RLS evaluation. They only ever answer "is the caller the owner?".
create function public.is_server_owner(p_server uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.minecraft_servers s
                 where s.id = p_server and s.owner_id = auth.uid());
$$;

create function public.is_guild_owner(p_guild uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.discord_guilds g
                 where g.id = p_guild and g.owner_id = auth.uid());
$$;

-- Association between a Minecraft server and a Discord guild (both must be the caller's).
create table public.server_guild_links (
  server_id  uuid not null references public.minecraft_servers (id) on delete cascade,
  guild_id   uuid not null references public.discord_guilds (id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (server_id, guild_id)
);
create index server_guild_links_guild_idx on public.server_guild_links (guild_id);

-- ---------------------------------------------------------------- plugin connection
-- Hashed plugin credentials. Service role only; the plaintext key is shown once at creation.
create table public.server_credentials (
  id           uuid primary key default gen_random_uuid(),
  server_id    uuid not null references public.minecraft_servers (id) on delete cascade,
  key_prefix   text not null unique,
  key_hash     text not null,
  created_at   timestamptz not null default now(),
  expires_at   timestamptz,
  revoked_at   timestamptz,
  last_used_at timestamptz
);
create index server_credentials_server_idx on public.server_credentials (server_id);

-- Pending Discord<->Minecraft link codes. Service role only.
create table public.link_codes (
  id          uuid primary key default gen_random_uuid(),
  server_id   uuid not null references public.minecraft_servers (id) on delete cascade,
  mc_uuid     uuid not null,
  mc_username text not null,
  code        text not null check (code ~ '^[0-9]{6}$'),
  expires_at  timestamptz not null,
  consumed_at timestamptz,
  created_at  timestamptz not null default now()
);
-- At most one live code per value, so a code identifies exactly one player.
create unique index link_codes_live_code_idx on public.link_codes (code) where consumed_at is null;
create index link_codes_expiry_idx on public.link_codes (expires_at);

create function public.purge_expired_link_codes() returns integer
language sql security definer set search_path = public as $$
  with d as (delete from public.link_codes
             where consumed_at is not null or expires_at < now() returning 1)
  select count(*)::integer from d;
$$;
revoke all on function public.purge_expired_link_codes() from public, anon, authenticated;

-- ---------------------------------------------------------------- players & links
create table public.minecraft_players (
  id            uuid primary key default gen_random_uuid(),
  server_id     uuid not null references public.minecraft_servers (id) on delete cascade,
  mc_uuid       uuid not null,
  username      text not null,
  first_seen_at timestamptz not null default now(),
  last_seen_at  timestamptz not null default now(),
  unique (server_id, mc_uuid)
);
create index minecraft_players_username_idx on public.minecraft_players (server_id, lower(username));

create table public.linked_accounts (
  id               uuid primary key default gen_random_uuid(),
  mc_uuid          uuid not null unique,
  mc_username      text not null,
  discord_user_id  text not null unique check (discord_user_id ~ '^[0-9]{15,20}$'),
  linked_via_server uuid references public.minecraft_servers (id) on delete set null,
  linked_at        timestamptz not null default now()
);

-- A server owner may see links for players who have played on one of their servers.
create function public.owns_player(p_mc_uuid uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.minecraft_players p
                 join public.minecraft_servers s on s.id = p.server_id
                 where p.mc_uuid = p_mc_uuid and s.owner_id = auth.uid());
$$;

-- ---------------------------------------------------------------- settings
create table public.server_settings (
  server_id  uuid primary key references public.minecraft_servers (id) on delete cascade,
  settings   jsonb not null default '{}'::jsonb check (jsonb_typeof(settings) = 'object'),
  updated_at timestamptz not null default now()
);
create trigger server_settings_updated before update on public.server_settings
  for each row execute function public.set_updated_at();

create table public.guild_settings (
  guild_id                 uuid primary key references public.discord_guilds (id) on delete cascade,
  prefix                   text not null default '!' check (char_length(prefix) between 1 and 5),
  leveling_xp_per_message  integer not null default 15 check (leveling_xp_per_message > 0),
  leveling_cooldown_seconds integer not null default 60 check (leveling_cooldown_seconds >= 0),
  report_channel_id        text check (report_channel_id is null or report_channel_id ~ '^[0-9]{15,20}$'),
  ticket_category_id       text check (ticket_category_id is null or ticket_category_id ~ '^[0-9]{15,20}$'),
  ticket_staff_role_id     text check (ticket_staff_role_id is null or ticket_staff_role_id ~ '^[0-9]{15,20}$'),
  welcome_channel_id       text check (welcome_channel_id is null or welcome_channel_id ~ '^[0-9]{15,20}$'),
  welcome_message          text,
  goodbye_message          text,
  log_channel_id           text check (log_channel_id is null or log_channel_id ~ '^[0-9]{15,20}$'),
  settings                 jsonb not null default '{}'::jsonb check (jsonb_typeof(settings) = 'object'),
  updated_at               timestamptz not null default now()
);
create trigger guild_settings_updated before update on public.guild_settings
  for each row execute function public.set_updated_at();

create table public.chat_bridges (
  id                 uuid primary key default gen_random_uuid(),
  server_id          uuid not null,
  guild_id           uuid not null,
  discord_channel_id text not null check (discord_channel_id ~ '^[0-9]{15,20}$'),
  enabled            boolean not null default true,
  relay_chat         boolean not null default true,
  relay_joins        boolean not null default true,
  relay_quits        boolean not null default true,
  relay_deaths       boolean not null default true,
  relay_advancements boolean not null default true,
  created_at         timestamptz not null default now(),
  -- A bridge can only exist between a server and a guild that are linked.
  foreign key (server_id, guild_id)
    references public.server_guild_links (server_id, guild_id) on delete cascade,
  unique (server_id, discord_channel_id)
);

create table public.role_mappings (
  id              uuid primary key default gen_random_uuid(),
  guild_id        uuid not null references public.discord_guilds (id) on delete cascade,
  discord_role_id text not null check (discord_role_id ~ '^[0-9]{15,20}$'),
  mc_group        text not null check (char_length(mc_group) between 1 and 64),
  unique (guild_id, discord_role_id, mc_group)
);

-- ---------------------------------------------------------------- community data (service-role writes)
create table public.moderation_actions (
  id                   uuid primary key default gen_random_uuid(),
  guild_id             uuid not null references public.discord_guilds (id) on delete cascade,
  target_discord_id    text not null check (target_discord_id ~ '^[0-9]{15,20}$'),
  moderator_discord_id text check (moderator_discord_id is null or moderator_discord_id ~ '^[0-9]{15,20}$'),
  moderator_name       text,
  action               public.moderation_action_type not null,
  reason               text not null default 'No reason provided',
  created_at           timestamptz not null default now(),
  expires_at           timestamptz,
  revoked_at           timestamptz  -- set instead of deleting, e.g. when warnings are cleared
);
create index moderation_actions_target_idx
  on public.moderation_actions (guild_id, target_discord_id, created_at desc);

create table public.leveling (
  guild_id        uuid not null references public.discord_guilds (id) on delete cascade,
  discord_user_id text not null check (discord_user_id ~ '^[0-9]{15,20}$'),
  xp              bigint not null default 0 check (xp >= 0),
  updated_at      timestamptz not null default now(),
  primary key (guild_id, discord_user_id)
);
create index leveling_leaderboard_idx on public.leveling (guild_id, xp desc);

create table public.economy_balances (
  guild_id        uuid not null references public.discord_guilds (id) on delete cascade,
  discord_user_id text not null check (discord_user_id ~ '^[0-9]{15,20}$'),
  balance         bigint not null default 0 check (balance >= 0),
  updated_at      timestamptz not null default now(),
  primary key (guild_id, discord_user_id)
);

create table public.economy_transactions (
  id              uuid primary key default gen_random_uuid(),
  guild_id        uuid not null references public.discord_guilds (id) on delete cascade,
  discord_user_id text not null check (discord_user_id ~ '^[0-9]{15,20}$'),
  amount          bigint not null check (amount <> 0),
  balance_after   bigint not null check (balance_after >= 0),
  kind            text not null check (kind in ('earn', 'spend', 'transfer', 'admin', 'reward')),
  reference       text,
  created_at      timestamptz not null default now()
);
create index economy_transactions_user_idx
  on public.economy_transactions (guild_id, discord_user_id, created_at desc);

create table public.tickets (
  id                  uuid primary key default gen_random_uuid(),
  guild_id            uuid not null references public.discord_guilds (id) on delete cascade,
  discord_channel_id  text not null check (discord_channel_id ~ '^[0-9]{15,20}$'),
  opener_discord_id   text not null check (opener_discord_id ~ '^[0-9]{15,20}$'),
  reason              text,
  status              public.ticket_status not null default 'open',
  created_at          timestamptz not null default now(),
  closed_at           timestamptz,
  closed_by_discord_id text,
  unique (guild_id, discord_channel_id)
);
create index tickets_guild_status_idx on public.tickets (guild_id, status);

-- ---------------------------------------------------------------- logs, events, backups
create table public.activity_logs (
  id         bigint generated always as identity primary key,
  owner_id   uuid not null references public.profiles (id) on delete cascade,
  server_id  uuid references public.minecraft_servers (id) on delete set null,
  guild_id   uuid references public.discord_guilds (id) on delete set null,
  actor      text not null,
  action     text not null,
  details    jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index activity_logs_owner_idx on public.activity_logs (owner_id, created_at desc);

-- Raw plugin events. (server_id, event_id) is unique, so replays are rejected (duplicate protection).
create table public.server_events (
  id          bigint generated always as identity primary key,
  server_id   uuid not null references public.minecraft_servers (id) on delete cascade,
  event_id    uuid not null,
  event_type  text not null,
  payload     jsonb not null default '{}'::jsonb,
  received_at timestamptz not null default now(),
  unique (server_id, event_id)
);
create index server_events_server_idx on public.server_events (server_id, received_at desc);

create table public.backups (
  id           uuid primary key default gen_random_uuid(),
  server_id    uuid not null references public.minecraft_servers (id) on delete cascade,
  kind         text not null check (kind in ('config', 'data')),
  storage_path text not null,
  size_bytes   bigint check (size_bytes is null or size_bytes >= 0),
  created_at   timestamptz not null default now()
);

-- ================================================================ ROW LEVEL SECURITY
alter table public.profiles             enable row level security;
alter table public.minecraft_servers    enable row level security;
alter table public.discord_guilds       enable row level security;
alter table public.server_guild_links   enable row level security;
alter table public.server_credentials   enable row level security;
alter table public.link_codes           enable row level security;
alter table public.minecraft_players    enable row level security;
alter table public.linked_accounts      enable row level security;
alter table public.server_settings      enable row level security;
alter table public.guild_settings       enable row level security;
alter table public.chat_bridges         enable row level security;
alter table public.role_mappings        enable row level security;
alter table public.moderation_actions   enable row level security;
alter table public.leveling             enable row level security;
alter table public.economy_balances     enable row level security;
alter table public.economy_transactions enable row level security;
alter table public.tickets              enable row level security;
alter table public.activity_logs        enable row level security;
alter table public.server_events        enable row level security;
alter table public.backups              enable row level security;

-- profiles: read/update own row (update limited to display_name/avatar_url by column grants below)
create policy profiles_select_own on public.profiles for select to authenticated
  using (id = auth.uid());
create policy profiles_update_own on public.profiles for update to authenticated
  using (id = auth.uid()) with check (id = auth.uid());

-- minecraft_servers: full control of own servers
create policy servers_select_own on public.minecraft_servers for select to authenticated
  using (owner_id = auth.uid());
create policy servers_insert_own on public.minecraft_servers for insert to authenticated
  with check (owner_id = auth.uid());
create policy servers_update_own on public.minecraft_servers for update to authenticated
  using (owner_id = auth.uid()) with check (owner_id = auth.uid());
create policy servers_delete_own on public.minecraft_servers for delete to authenticated
  using (owner_id = auth.uid());

-- discord_guilds: read/remove own. Registration goes through the backend, which verifies
-- via Discord OAuth that the user really manages the guild.
create policy guilds_select_own on public.discord_guilds for select to authenticated
  using (owner_id = auth.uid());
create policy guilds_delete_own on public.discord_guilds for delete to authenticated
  using (owner_id = auth.uid());

-- server_guild_links: both ends must belong to the caller
create policy links_select_own on public.server_guild_links for select to authenticated
  using (public.is_server_owner(server_id) and public.is_guild_owner(guild_id));
create policy links_insert_own on public.server_guild_links for insert to authenticated
  with check (public.is_server_owner(server_id) and public.is_guild_owner(guild_id));
create policy links_delete_own on public.server_guild_links for delete to authenticated
  using (public.is_server_owner(server_id) and public.is_guild_owner(guild_id));

-- server_credentials, link_codes: RLS on, no policies, no grants => service role only.

-- player data: owners read, service role writes
create policy players_select_own on public.minecraft_players for select to authenticated
  using (public.is_server_owner(server_id));
create policy linked_accounts_select_own on public.linked_accounts for select to authenticated
  using (public.owns_player(mc_uuid));

-- settings: owners read and write
create policy server_settings_all_own on public.server_settings for all to authenticated
  using (public.is_server_owner(server_id)) with check (public.is_server_owner(server_id));
create policy guild_settings_all_own on public.guild_settings for all to authenticated
  using (public.is_guild_owner(guild_id)) with check (public.is_guild_owner(guild_id));

create policy chat_bridges_all_own on public.chat_bridges for all to authenticated
  using (public.is_server_owner(server_id) and public.is_guild_owner(guild_id))
  with check (public.is_server_owner(server_id) and public.is_guild_owner(guild_id));
create policy role_mappings_all_own on public.role_mappings for all to authenticated
  using (public.is_guild_owner(guild_id)) with check (public.is_guild_owner(guild_id));

-- community data: owners read only
create policy moderation_select_own on public.moderation_actions for select to authenticated
  using (public.is_guild_owner(guild_id));
create policy leveling_select_own on public.leveling for select to authenticated
  using (public.is_guild_owner(guild_id));
create policy economy_balances_select_own on public.economy_balances for select to authenticated
  using (public.is_guild_owner(guild_id));
create policy economy_tx_select_own on public.economy_transactions for select to authenticated
  using (public.is_guild_owner(guild_id));
create policy tickets_select_own on public.tickets for select to authenticated
  using (public.is_guild_owner(guild_id));

-- logs / events / backups: owners read only (append-only for the backend)
create policy activity_select_own on public.activity_logs for select to authenticated
  using (owner_id = auth.uid());
create policy events_select_own on public.server_events for select to authenticated
  using (public.is_server_owner(server_id));
create policy backups_select_own on public.backups for select to authenticated
  using (public.is_server_owner(server_id));

-- ================================================================ GRANTS
-- Supabase grants broad table privileges to anon/authenticated by default; RLS is the gate,
-- but we also narrow privileges so a missing policy can never become an exposure.
revoke all on all tables in schema public from anon;
revoke all on all tables in schema public from authenticated;
revoke all on all sequences in schema public from anon, authenticated;

grant select on public.profiles to authenticated;
grant update (display_name, avatar_url) on public.profiles to authenticated;

grant select, delete on public.minecraft_servers to authenticated;
grant insert (owner_id, name) on public.minecraft_servers to authenticated;
grant update (name) on public.minecraft_servers to authenticated;

grant select, delete on public.discord_guilds to authenticated;

grant select, insert, delete on public.server_guild_links to authenticated;
grant select on public.minecraft_players, public.linked_accounts to authenticated;
grant select, insert, update, delete on public.server_settings, public.guild_settings,
  public.chat_bridges, public.role_mappings to authenticated;
grant select on public.moderation_actions, public.leveling, public.economy_balances,
  public.economy_transactions, public.tickets, public.activity_logs,
  public.server_events, public.backups to authenticated;
-- server_credentials and link_codes: intentionally no grants.

-- New tables added by later migrations must enable RLS and add grants explicitly.
