-- Voice notes (#1727): save_moment sets and removes a moment's voice note,
-- delete_moment returns its file.
--
-- Both bodies are copied verbatim from 20261012090100_moments_split_writers.sql
-- (the latest definition of each), plus:
--   save_moment   new keys `voice` { id, storage_path, duration_ms } and
--                 `remove_voice`; `invalid_voice` / `invalid_payload` (22023);
--                 moment_empty now means no name, no snap and no voice note,
--                 checked last so removing the only voice of an unnamed,
--                 photo-less moment rolls back.
--   delete_moment also returns `voice_storage_paths` (text array, [] when none)
--                 beside `storage_paths`; the voice_notes row itself goes with
--                 the moment (on delete cascade).
-- `create or replace` instead of `create`: same signatures and return types.
--
-- Standing-rule check: not a purge_account re-emission, and no emotion or
-- domain is inserted, so sync_achievement_catalog() does not apply.

-- save_moment ------------------------------------------------------------------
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

-- delete_moment: the moment, its pebbles, snaps and voice note; returns the files to remove ------
create or replace function public.delete_moment(p_moment_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user  uuid := auth.uid();
  v_p     record;
  v_total int;
  v_paths text[];
  v_voice_paths text[];
begin
  if not exists (select 1 from public.moments where id = p_moment_id and user_id = v_user) then
    raise exception 'moment_not_found' using errcode = 'P0002';
  end if;
  -- Every pebble on the moment, not only the caller's: forward-compatible with
  -- participants, whose pebbles go with the moment and whose karma must follow.
  for v_p in select id, user_id from public.pebbles where moment_id = p_moment_id loop
    select coalesce(sum(delta), 0) into v_total from public.karma_events where ref_id = v_p.id and user_id = v_p.user_id;
    if v_total > 0 then
      insert into public.karma_events (user_id, delta, reason, ref_id) values (v_p.user_id, -v_total, 'pebble_deleted', v_p.id);
    end if;
  end loop;
  select coalesce(array_agg(storage_path), '{}') into v_paths from public.snaps where moment_id = p_moment_id;
  select coalesce(array_agg(storage_path), '{}') into v_voice_paths from public.voice_notes where moment_id = p_moment_id;
  delete from public.moments where id = p_moment_id;
  return jsonb_build_object('storage_paths', to_jsonb(v_paths), 'voice_storage_paths', to_jsonb(v_voice_paths));
end;
$$;

-- Re-stated for clarity (create or replace keeps them) --------------------------
revoke all on function public.save_moment(jsonb)  from public, anon;
revoke all on function public.delete_moment(uuid) from public, anon;
grant execute on function public.save_moment(jsonb)  to authenticated;
grant execute on function public.delete_moment(uuid) to authenticated;
