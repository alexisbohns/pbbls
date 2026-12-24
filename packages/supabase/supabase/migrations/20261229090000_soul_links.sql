-- A soul can be linked to a connection, and who to share with is suggested (#1871).
-- Spec: docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md
--
-- "Léa in my journal is Léa in my connections" is the owner's own filing. The
-- other person never learns of it: souls stays readable by its owner alone, and
-- no projection may carry connection_id out of it. A link suggests, and never
-- shares.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted.
-- Both delete the connection, and the foreign key clears the link on whichever
-- side remains; verify-account-purge.ts and verify-moment-souls.ts assert it.
-- No emotion or domain inserts.

-- ---------------------------------------------------------------------------
-- 1. The column: one connection per soul, one soul per connection, per owner.
-- ---------------------------------------------------------------------------
alter table public.souls
  add column connection_id uuid references public.connections(id) on delete set null;
-- Per owner: both sides of a connection may link their own soul to it.
create unique index souls_user_connection_idx
  on public.souls (user_id, connection_id) where connection_id is not null;
-- For the foreign key: the index above starts with user_id.
create index souls_connection_idx
  on public.souls (connection_id) where connection_id is not null;
comment on column public.souls.connection_id is
  'The owner''s connection this soul is, or null. Private to the soul''s owner: never in a cross-user projection. Written by link_soul only.';

-- ---------------------------------------------------------------------------
-- 2. The owner does not write the link directly.
-- ---------------------------------------------------------------------------
-- Same shape and exemption as enforce_moment_audience_columns. `on delete set
-- null` runs as the table's owner, whoever deletes the connection, and passes.
create function public.enforce_soul_connection_column()
returns trigger
language plpgsql
set search_path = public
as $$
begin
  if current_user not in ('authenticated', 'anon') then return new; end if;
  if tg_op = 'INSERT' then
    if new.connection_id is null then return new; end if;
  elsif new.connection_id is not distinct from old.connection_id then
    return new;
  end if;
  raise exception 'souls_connection_column'
    using hint = 'connection_id is written by link_soul, not directly.';
end;
$$;
revoke all on function public.enforce_soul_connection_column() from public, anon, authenticated;
create trigger souls_connection_guard
  before insert or update of connection_id on public.souls
  for each row execute function public.enforce_soul_connection_column();

-- ---------------------------------------------------------------------------
-- 3. The writer.
-- ---------------------------------------------------------------------------
create function public.link_soul(p_soul_id uuid, p_connection_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user uuid := auth.uid();
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;

  -- Locked, so a connection removed meanwhile is either gone here or waits for
  -- this link and then clears it. Taken before the soul's row, the order
  -- remove_connection takes them in.
  if p_connection_id is not null then
    perform 1 from public.connections c
     where c.id = p_connection_id and v_user in (c.user_a, c.user_b)
       for key share;
    if not found then
      raise exception 'connection_not_found' using errcode = 'P0002';
    end if;
  end if;

  update public.souls set connection_id = p_connection_id
   where id = p_soul_id and user_id = v_user;
  if not found then
    raise exception 'soul_not_owned' using errcode = '42501';
  end if;
exception
  -- souls_user_connection_idx is the check, so two calls at once get the same
  -- answer as two in a row.
  when unique_violation then
    raise exception 'connection_already_linked' using errcode = '23505';
end;
$$;
revoke all on function public.link_soul(uuid, uuid) from public, anon;
grant execute on function public.link_soul(uuid, uuid) to authenticated;
comment on function public.link_soul(uuid, uuid) is
  'Links one of the caller''s souls to one of their connections, replacing its previous link; a null connection unlinks. Shares nothing, withdraws nothing, and the other person is never told.';

-- ---------------------------------------------------------------------------
-- 4. Who to share with.
-- ---------------------------------------------------------------------------
-- Runs as the caller, so RLS stays the backstop. Every table is still narrowed
-- to the caller's own rows here: p_moment_id may be anyone's.
create function public.sharing_suggestions(p_moment_id uuid default null, p_limit int default 8)
returns uuid[]
language sql
stable
security invoker
set search_path = ''
as $$
  select coalesce(array(
    select c.id
      from public.connections c
     where (select auth.uid()) in (c.user_a, c.user_b)
       -- remove_connection deletes the connection as it blocks; this keeps the
       -- person out if the two ever disagree.
       and not private.is_blocked_with(case when c.user_a = (select auth.uid()) then c.user_b else c.user_a end)
     order by
       -- 1. Linked to someone noted on this moment.
       exists (
         select 1
           from public.moment_souls ms
           join public.moments m on m.id = ms.moment_id and m.user_id = (select auth.uid())
           join public.souls   s on s.id = ms.soul_id   and s.user_id = (select auth.uid())
          where ms.moment_id = p_moment_id and s.connection_id = c.id
       ) desc,
       -- 2. Named most recently on one of the caller's moments.
       (
         select max(ma.created_at)
           from public.moment_audience ma
           join public.moments m on m.id = ma.moment_id and m.user_id = (select auth.uid())
          where ma.connection_id = c.id
       ) desc nulls last,
       -- 3. The newest connection.
       c.created_at desc,
       c.id
     limit least(greatest(coalesce(p_limit, 8), 1), 50)
  ), '{}');
$$;
revoke all on function public.sharing_suggestions(uuid, int) from public, anon;
grant execute on function public.sharing_suggestions(uuid, int) to authenticated;
comment on function public.sharing_suggestions(uuid, int) is
  'Ids of the caller''s connections, best guess first: linked to a soul noted on p_moment_id, then named most recently on a moment of theirs, then the newest. p_limit is held to 1..50. {} with no connection.';
