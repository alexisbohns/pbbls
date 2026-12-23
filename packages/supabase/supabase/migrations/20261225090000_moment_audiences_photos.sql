-- Moment audiences, part 4: shared photos (#1849).
-- Spec: docs/superpowers/specs/2026-12-22-moment-audiences-design.md
--
-- A photo follows its moment when the owner says so, and stays private
-- otherwise. This opens the file itself to the people the moment is shared
-- with, and to a moderator when one of them reports it.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted;
-- no new table; no emotion or domain inserts.

-- ---------------------------------------------------------------------------
-- 1. Who may open a photo file.
-- ---------------------------------------------------------------------------
-- Both helpers are definer because a subquery written in a storage policy runs
-- under the reader's own RLS, and snaps, moments and content_reports are closed
-- to them. Both live in private: in public they would be RPCs.

-- Object names are {author}/{snap id}/{original|thumb}.jpg. The pattern is
-- tested before the cast because this runs on any object name, and a cast that
-- raises would break the reader's whole listing. 'public' is left out:
-- can_read_moment is then true for every signed-in user, who could list the
-- files.
create function private.can_read_shared_photo(p_name text)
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
       and m.audience in ('people', 'connections')
       and private.can_read_moment(m.id));
end;
$$;
revoke all on function private.can_read_shared_photo(text) from public, anon;
grant execute on function private.can_read_shared_photo(text) to authenticated;

-- An admin opens the photos a report names, and no other. It reads the
-- snapshot, which report_content writes from the snap's own ids, so a photo
-- unshared after the report is still there to judge. Resolved reports count
-- too: an appeal is judged on the same photo.
create function private.is_reported_photo(p_name text)
returns boolean
language plpgsql
security definer
stable
set search_path = ''
as $$
begin
  if not public.is_admin((select auth.uid())) then
    return false;
  end if;
  return exists (
    select 1 from public.content_reports r
     where r.target_kind = 'moment'
       and r.target_snapshot->'photos' @> jsonb_build_array(jsonb_build_object(
             'storage_path', split_part(p_name, '/', 1) || '/' || split_part(p_name, '/', 2))));
end;
$$;
revoke all on function private.is_reported_photo(text) from public, anon;
grant execute on function private.is_reported_photo(text) to authenticated;

create policy "pebbles_media_shared_select" on storage.objects
  for select to authenticated
  using (bucket_id = 'pebbles-media' and private.can_read_shared_photo(name));

create policy "pebbles_media_reported_select" on storage.objects
  for select to authenticated
  using (bucket_id = 'pebbles-media' and private.is_reported_photo(name));

-- ---------------------------------------------------------------------------
-- 2. The writer accepts the photo.
-- ---------------------------------------------------------------------------
-- Copied from 20261224090000 §3. New: photos_shared follows p_share_photos,
-- still refused at 'public'. `create or replace` keeps its grants.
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
  -- A photo's path carries its owner's id, so it cannot go to an open link as
  -- it is (part 8).
  if v_photos and p_audience = 'public' then
    raise exception 'photos_not_available' using errcode = 'P0001';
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
  'Sets who sees one of the caller''s moments, replacing the previous choice whole. people needs at least one of the caller''s connections; the other levels take none. p_share_photos shares the moment''s photos with the same people; at public it is refused (photos_not_available), at secret it is ignored.';

-- ---------------------------------------------------------------------------
-- 3. save_moment: a changed photo is private again.
-- ---------------------------------------------------------------------------
-- Copied from 20261208000820_voice_notes_writers.sql. New: v_old_snaps and the
-- reset after the snaps are replaced. `create or replace` keeps its grants.
create or replace function public.save_moment(payload jsonb)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user      uuid := auth.uid();
  v_id        uuid := nullif(payload->>'id', '')::uuid;
  v_name      text := nullif(btrim(coalesce(payload->>'name', '')), '');
  v_when      timestamptz := date_trunc('second', (payload->>'happened_at')::timestamptz);
  v_snap      record;
  v_max_media int;
  v_snaps     int;
  v_voice     jsonb;
  v_voice_id  uuid;
  v_voice_ms  int;
  v_old_snaps uuid[];
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  perform private.assert_jsonb_array(payload, 'snaps');

  if v_id is null then
    insert into public.moments (user_id, name, description, happened_at)
    values (v_user, v_name, nullif(payload->>'description', ''), coalesce(v_when, date_trunc('second', now())))
    returning id into v_id;
  else
    update public.moments set
      name        = case when private.jsonb_has(payload, 'name') then v_name else name end,
      description = case when private.jsonb_has(payload, 'description') then nullif(payload->>'description', '') else description end,
      happened_at = coalesce(v_when, happened_at)
    where id = v_id and user_id = v_user;
    if not found then
      raise exception 'moment_not_found' using errcode = 'P0002';
    end if;
  end if;

  -- snaps: whole-set replace, per-moment quota (the profile column keeps its
  -- historical name). auth.uid() matches profiles.user_id, not profiles.id (#618).
  if private.jsonb_has(payload, 'snaps') then
    select coalesce(max_media_per_pebble, 1) into v_max_media
      from public.profiles where user_id = v_user;
    if jsonb_array_length(payload->'snaps') > coalesce(v_max_media, 1) then
      raise exception 'media_quota_exceeded' using errcode = 'P0001';
    end if;
    v_old_snaps := array(select s.id from public.snaps s where s.moment_id = v_id order by s.id);
    delete from public.snaps where moment_id = v_id;
    for v_snap in select * from jsonb_array_elements(payload->'snaps') loop
      if nullif(v_snap.value->>'storage_path', '') is null then
        raise exception 'invalid_snap' using errcode = '22023', detail = 'storage_path is required';
      end if;
      insert into public.snaps (id, moment_id, user_id, storage_path, sort_order)
      values (
        coalesce(nullif(v_snap.value->>'id', '')::uuid, gen_random_uuid()),
        v_id, v_user, v_snap.value->>'storage_path',
        coalesce((v_snap.value->>'sort_order')::smallint, 0)
      );
    end loop;
    -- A changed photo is private again until its owner says otherwise: the yes
    -- was given for the photos of that moment. Never turned on from here.
    if v_old_snaps is distinct from array(select s.id from public.snaps s where s.moment_id = v_id order by s.id) then
      update public.moments set photos_shared = false where id = v_id and photos_shared;
    end if;
  end if;

  -- voice note (#1727): one per moment. `voice` replaces it (delete then insert),
  -- `remove_voice` drops it; an absent or null key leaves it alone. The path is
  -- fixed to {caller}/{voice id}/voice.m4a so a row can only name the caller's own
  -- file. The caller deletes the old file through Storage once this call succeeds.
  if private.jsonb_has(payload, 'voice') then
    if coalesce((payload->>'remove_voice')::boolean, false) then
      raise exception 'invalid_payload' using errcode = '22023', detail = 'voice and remove_voice are exclusive';
    end if;
    v_voice := payload->'voice';
    if jsonb_typeof(v_voice) <> 'object' then
      raise exception 'invalid_voice' using errcode = '22023', detail = 'voice must be an object';
    end if;
    v_voice_id := nullif(v_voice->>'id', '')::uuid;
    v_voice_ms := (v_voice->>'duration_ms')::int;
    if v_voice_id is null
       or (v_voice->>'storage_path') is distinct from lower(v_user::text || '/' || v_voice_id::text || '/voice.m4a') then
      raise exception 'invalid_voice' using errcode = '22023', detail = 'storage_path must be {user id}/{voice id}/voice.m4a';
    end if;
    if v_voice_ms is null or v_voice_ms not between 1000 and 60000 then
      raise exception 'invalid_voice' using errcode = '22023', detail = 'duration_ms must be between 1000 and 60000';
    end if;
    delete from public.voice_notes where moment_id = v_id;
    insert into public.voice_notes (id, moment_id, user_id, storage_path, duration_ms)
    values (v_voice_id, v_id, v_user, v_voice->>'storage_path', v_voice_ms);
  elsif coalesce((payload->>'remove_voice')::boolean, false) then
    delete from public.voice_notes where moment_id = v_id;
  end if;

  -- D3: a date plus a name, a photo or a voice note. Raising here rolls the whole call back.
  select count(*) into v_snaps from public.snaps where moment_id = v_id;
  if (select m.name from public.moments m where m.id = v_id) is null and v_snaps = 0
     and not exists (select 1 from public.voice_notes vn where vn.moment_id = v_id) then
    raise exception 'moment_empty' using errcode = 'P0001';
  end if;

  return v_id;
end;
$$;

-- ---------------------------------------------------------------------------
-- 4. The moderation queue says who the moment is shared with.
-- ---------------------------------------------------------------------------
-- Copied from 20261012090300 §3. The moment's audience replaces the widest
-- pebble visibility. The reported photos are in target_snapshot already.
create or replace function public.admin_list_content_reports(p_status text default null)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_result jsonb;
begin
  if not public.is_admin(auth.uid()) then
    raise exception 'not_admin' using errcode = '42501';
  end if;

  -- created_at is emitted as fixed-width ISO-8601 UTC, so ordering on the text
  -- is chronological.
  select coalesce(jsonb_agg(to_jsonb(t) order by t.created_at), '[]'::jsonb)
  into v_result
  from (
    select
      r.id              as id,
      r.reporter_id     as reporter_id,
      r.target_kind     as target_kind,
      r.target_id       as target_id,
      r.target_user_id  as target_user_id,
      r.reason          as reason,
      r.detail          as detail,
      r.target_snapshot as target_snapshot,
      r.status          as status,
      r.resolution_note as resolution_note,
      r.resolved_at     as resolved_at,
      r.resolved_by     as resolved_by,
      to_char(r.created_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"') as created_at,
      -- The orphan flag: the owner deleted the reported content themselves,
      -- which is self-remediation. The snapshot still says what was reported.
      (case r.target_kind
         when 'moment'  then not exists (select 1 from public.moments  m  where m.id      = r.target_id)
         when 'profile' then not exists (select 1 from public.profiles pr where pr.user_id = r.target_id)
         else                not exists (select 1 from public.glyphs   g  where g.id      = r.target_id)
       end) as target_missing,
      -- The signal that separates one bad moment from a bad account.
      (select count(*)
         from public.content_reports o
        where o.target_kind = r.target_kind
          and o.target_id   = r.target_id
          and o.status      = 'open') as open_reports_against_target,
      -- Live content beside the snapshot: the two disagreeing IS the evidence
      -- that the owner edited after being reported.
      (case r.target_kind
         when 'moment' then (select jsonb_build_object(
                               'name', m.name, 'description', m.description,
                               'hidden', m.hidden_at is not null,
                               'audience', m.audience)
                               from public.moments m where m.id = r.target_id)
         when 'profile' then (select jsonb_build_object(
                               'handle', pr.handle, 'display_name', pr.display_name,
                               'public_profile', pr.public_profile)
                               from public.profiles pr where pr.user_id = r.target_id)
         else (select jsonb_build_object(
                 'name', g.name,
                 'listed', exists (select 1 from public.glyph_submissions s
                                    where s.glyph_id = g.id and s.listed))
                 from public.glyphs g where g.id = r.target_id)
       end) as target_live
    from public.content_reports r
    where p_status is null or r.status = p_status
  ) t;

  return v_result;
end;
$$;
