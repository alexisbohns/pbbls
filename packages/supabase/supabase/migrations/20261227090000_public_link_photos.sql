-- Moment audiences, part 8: the photo on public links (#1849).
-- Spec: docs/superpowers/specs/2026-12-22-moment-audiences-design.md
--
-- A stored photo's path starts with its owner's id, which a public link must
-- not give away. The link's projection therefore names a photo by its own id
-- only, and the shared-photo edge function serves the file.
--
-- Additive for installed apps: they never ask for the photo at 'public'.
-- Moments already public keep photos_shared = false until their owner says yes.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted;
-- no new table; no emotion or domain inserts.

-- ---------------------------------------------------------------------------
-- 1. The writer accepts the photo at every level but secret.
-- ---------------------------------------------------------------------------
-- Copied from 20261225090000 §2, minus the refusal at 'public'.
create or replace function public.set_moment_audience(
  p_moment_id      uuid,
  p_audience       text,
  p_connection_ids uuid[] default null,
  p_share_photos   boolean default false
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user   uuid := auth.uid();
  v_ids    uuid[] := array(select distinct x from unnest(p_connection_ids) x);
  v_locked int;
  -- Secret shares nothing, whatever was asked.
  v_photos boolean := coalesce(p_share_photos, false) and p_audience is distinct from 'secret';
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  if not exists (select 1 from public.moments m where m.id = p_moment_id and m.user_id = v_user) then
    raise exception 'moment_not_found' using errcode = 'P0002';
  end if;
  if p_audience is null or p_audience not in ('secret', 'people', 'connections', 'public') then
    raise exception 'invalid_audience' using errcode = 'P0001';
  end if;
  if p_audience = 'people' and cardinality(v_ids) = 0 then
    raise exception 'audience_needs_people' using errcode = 'P0001';
  end if;
  if p_audience <> 'people' and cardinality(v_ids) > 0 then
    raise exception 'invalid_payload' using errcode = 'P0001';
  end if;

  -- The same lock as complete_pebble, which carries visibility to the audience:
  -- the two never interleave on one moment.
  perform pg_advisory_xact_lock(hashtextextended('complete_pebble:' || p_moment_id::text || ':' || v_user::text, 0));

  -- Locked, so a connection removed meanwhile waits for these rows and then
  -- cascades to them. A null id matches nothing and is refused like any other.
  select count(*) into v_locked from (
    select 1 from public.connections c
     where c.id = any (v_ids) and v_user in (c.user_a, c.user_b)
     order by c.id
       for key share
  ) mine;
  if v_locked <> cardinality(v_ids) then
    raise exception 'connection_not_found' using errcode = 'P0002';
  end if;

  update public.pebbles
     set visibility = private.audience_as_visibility(p_audience)
   where moment_id = p_moment_id and user_id = v_user
     and visibility <> private.audience_as_visibility(p_audience);
  update public.moments
     set audience = p_audience, photos_shared = v_photos
   where id = p_moment_id and (audience <> p_audience or photos_shared <> v_photos);

  -- The whole set is replaced; rows that stay keep their created_at.
  delete from public.moment_audience
   where moment_id = p_moment_id and connection_id <> all (v_ids);
  insert into public.moment_audience (moment_id, connection_id)
  select p_moment_id, x from unnest(v_ids) x
  on conflict (moment_id, connection_id) do nothing;
end;
$$;
comment on function public.set_moment_audience(uuid, text, uuid[], boolean) is
  'Sets who sees one of the caller''s moments, replacing the previous choice whole. people needs at least one of the caller''s connections; the other levels take none. p_share_photos shares the moment''s photos with the same people, the link''s readers included; at secret it is ignored.';

-- ---------------------------------------------------------------------------
-- 2. A connection opens a public moment's photo from their list.
-- ---------------------------------------------------------------------------
-- Copied from 20261225090000 §1. New: 'public', for the owner's connections
-- only. can_read_moment is true for every signed-in user at that level, and a
-- storage read policy also lets them list the files, owner ids included.
create or replace function private.can_read_shared_photo(p_name text)
returns boolean
language plpgsql
security definer
stable
set search_path = ''
as $$
declare
  v_snap text := split_part(p_name, '/', 2);
begin
  if v_snap !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    return false;
  end if;
  return exists (
    select 1
      from public.snaps s
      join public.moments m on m.id = s.moment_id and m.user_id = s.user_id
     where s.id = v_snap::uuid
       and s.user_id::text = split_part(p_name, '/', 1)
       and m.photos_shared
       and (m.audience in ('people', 'connections')
            or (m.audience = 'public' and exists (
                  select 1 from public.connections c
                   where c.user_a = least((select auth.uid()), m.user_id)
                     and c.user_b = greatest((select auth.uid()), m.user_id))))
       and private.can_read_moment(m.id));
end;
$$;

-- ---------------------------------------------------------------------------
-- 3. The link names the photos, by id only.
-- ---------------------------------------------------------------------------
-- Copied from 20261223090000 §8. New: photos. No storage_path, no author: anon
-- reads this. `create or replace` keeps its grants.
create or replace function public.get_shared_moment(p_id uuid)
returns jsonb
language sql
security definer
stable
set search_path = public
as $$
  select jsonb_build_object(
    'id', m.id,
    'name', m.name,
    'description', m.description,
    'happened_at', to_char(m.happened_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'),
    'photos', case when m.photos_shared then coalesce((
        select jsonb_agg(jsonb_build_object('id', s.id)
                         order by s.sort_order asc nulls last, s.created_at asc)
          from public.snaps s
         where s.moment_id = m.id and s.user_id = m.user_id), '[]'::jsonb)
      else '[]'::jsonb end
  )
  from public.moments m
  where m.audience = 'public'
    and m.hidden_at is null
    and m.id = coalesce(
      (select p.moment_id from public.pebbles p
         join public.moments o on o.id = p.moment_id and o.user_id = p.user_id
        where p.id = p_id),
      p_id);
$$;
comment on function public.get_shared_moment(uuid) is
  'The public-link projection of a moment, by moment id or by its owner''s pebble id. Null for anything that is not public, unknown ids included. photos holds ids only; the shared-photo edge function serves the files (#1849).';

-- ---------------------------------------------------------------------------
-- 4. Where the file is, for the edge function alone.
-- ---------------------------------------------------------------------------
-- The same conditions as the projection above, asked again on every request, so
-- withdrawing the link closes the file. The path is built from the snap's ids,
-- never from the stored storage_path, which the client supplies.
create function public.shared_link_photo_path(p_moment_id uuid, p_photo_id uuid)
returns text
language sql
security definer
stable
set search_path = ''
as $$
  select s.user_id::text || '/' || s.id::text
    from public.moments m
    join public.snaps s on s.moment_id = m.id and s.user_id = m.user_id
   where m.id = p_moment_id
     and s.id = p_photo_id
     and m.audience = 'public'
     and m.photos_shared
     and m.hidden_at is null;
$$;
revoke all on function public.shared_link_photo_path(uuid, uuid) from public, anon, authenticated;
grant execute on function public.shared_link_photo_path(uuid, uuid) to service_role;
comment on function public.shared_link_photo_path(uuid, uuid) is
  'Service role only: the storage folder of a photo shown on a public link, null when the link does not show it. The path carries the owner''s id, so it never leaves the shared-photo edge function (#1849).';
