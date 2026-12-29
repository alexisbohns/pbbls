-- The Karma scale (#1944): 4 a pebble, 5 when told.
-- Spec: docs/superpowers/specs/2026-12-29-karma-scale-design.md
--
-- A completed pebble earns 4, plus 1 when its moment has a text or a voice note,
-- once even with both. People, photos, domains, cards and a second emotion earn
-- nothing. Edits only add: the settlement never lowers a pebble, whether it lost
-- its words or earned more under an older scale. Deleting a pebble still takes
-- back what it earned (delete_pebble, delete_moment: unchanged). Past pebbles are
-- not recalculated here; each comes up to the scale on its next edit.
--
-- The settlement now has one home, private.settle_pebble_karma, called by
-- complete_pebble, set_moment_souls and, new, save_moment: words or a voice
-- added to a completed pebble were never paid.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted; no
-- emotion or domain inserts, so sync_achievement_catalog() is not re-run.

-- ---------------------------------------------------------------------------
-- 1. The formula.
-- ---------------------------------------------------------------------------
drop function public.compute_karma_delta(boolean, int, int, int, int);
create function public.compute_karma_delta(p_told boolean)
returns int
language sql
immutable
set search_path = public
as $$ select case when p_told then 5 else 4 end $$;
revoke all on function public.compute_karma_delta(boolean) from public, anon, authenticated;
comment on function public.compute_karma_delta(boolean) is
  'What a completed pebble earns: 4, or 5 when told by a text or a voice note (#1944). Mirrored by apps/web/lib/data/karma.ts.';

-- ---------------------------------------------------------------------------
-- 2. The settlement.
-- ---------------------------------------------------------------------------
-- Runs with its caller's rights: only the definer writers below call it, holding
-- the complete_pebble advisory lock, so two of them never read the same sum.
create function private.settle_pebble_karma(p_pebble_id uuid)
returns void
language plpgsql
set search_path = public
as $$
declare
  v_user   uuid;
  v_moment uuid;
  v_told   boolean;
  v_old    int;
  v_first  boolean;
  v_new    int;
begin
  -- No key: check_achievements may point an unlock at this pebble meanwhile.
  select p.user_id, p.moment_id into v_user, v_moment from public.pebbles p where p.id = p_pebble_id for no key update;
  if not found then
    return;
  end if;
  -- A text is more than blanks, as every client reads it.
  v_told := exists (select 1 from public.moments m where m.id = v_moment and m.description ~ '\S')
         or exists (select 1 from public.voice_notes vn where vn.moment_id = v_moment);
  v_new := public.compute_karma_delta(v_told);
  select coalesce(sum(ke.delta), 0), count(*) = 0 into v_old, v_first
    from public.karma_events ke where ke.ref_id = p_pebble_id and ke.user_id = v_user;
  -- Only adds.
  if v_new > v_old then
    insert into public.karma_events (user_id, delta, reason, ref_id)
    values (v_user, v_new - v_old, case when v_first then 'pebble_created' else 'pebble_enriched' end, p_pebble_id);
  end if;
end;
$$;
revoke all on function private.settle_pebble_karma(uuid) from public, anon, authenticated;
comment on function private.settle_pebble_karma(uuid) is
  'Brings a pebble''s karma up to what it earns now, and never down (#1944). For complete_pebble, set_moment_souls and save_moment only.';

-- ---------------------------------------------------------------------------
-- 3. The three writers.
-- ---------------------------------------------------------------------------
-- complete_pebble: copied from 20261230090000_second_emotion.sql; only the karma
-- block changed.
create or replace function public.complete_pebble(payload jsonb)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user          uuid := auth.uid();
  v_moment_id     uuid := (payload->>'moment_id')::uuid;
  v_pebble_id     uuid;
  v_is_new        boolean;
  v_soul_ids      uuid[];
  v_collection_ids uuid[];
  v_new           record;
  v_new_id        uuid;
  v_card          record;
  v_bad_collection uuid;
  v_bad_soul      uuid;
  v_visibility    text := payload->>'visibility';
  v_old_visibility text;
  v_has_emotions  boolean := private.jsonb_has(payload, 'emotion_ids');
  v_emotion_id    uuid;
  v_second_emotion_id uuid;
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  -- Owner today; "is a participant" when pairs land.
  if not exists (select 1 from public.moments m where m.id = v_moment_id and m.user_id = v_user) then
    raise exception 'moment_not_found' using errcode = 'P0002';
  end if;
  perform private.assert_jsonb_array(payload, 'domain_ids');
  perform private.assert_jsonb_array(payload, 'soul_ids');
  perform private.assert_jsonb_array(payload, 'new_souls');
  perform private.assert_jsonb_array(payload, 'collection_ids');
  perform private.assert_jsonb_array(payload, 'new_collections');
  perform private.assert_jsonb_array(payload, 'cards');
  perform private.assert_jsonb_array(payload, 'emotion_ids');

  -- emotions: `emotion_ids` is the whole answer, main first. `emotion_id` is
  -- read only without it.
  if v_has_emotions then
    if jsonb_array_length(payload->'emotion_ids') = 0 then
      raise exception 'pebble_needs_emotion' using errcode = 'P0001';
    end if;
    if jsonb_array_length(payload->'emotion_ids') > 2 then
      raise exception 'too_many_emotions' using errcode = 'P0001';
    end if;
    if payload->'emotion_ids' @> '[null]'::jsonb then
      raise exception 'invalid_payload' using errcode = '22023', detail = 'emotion_ids must hold ids';
    end if;
    v_emotion_id := (payload->'emotion_ids'->>0)::uuid;
    v_second_emotion_id := (payload->'emotion_ids'->>1)::uuid;
    if v_second_emotion_id = v_emotion_id then
      raise exception 'duplicate_emotion' using errcode = 'P0001';
    end if;
  else
    v_emotion_id := (payload->>'emotion_id')::uuid;
  end if;

  -- Serialise completions of one (moment, user): closes the double-insert and
  -- the stale karma-sum races. Taken after validation so a rejected call never
  -- waits; the unique index stays as the loud backstop (house pattern:
  -- 20261007120000 record_consent).
  perform pg_advisory_xact_lock(hashtextextended('complete_pebble:' || v_moment_id::text || ':' || v_user::text, 0));

  select id, visibility into v_pebble_id, v_old_visibility from public.pebbles where moment_id = v_moment_id and user_id = v_user;
  v_is_new := v_pebble_id is null;

  -- D2: a pebble needs at least one domain. Required on insert; on update the
  -- key may be absent or null (keep) but never empty.
  if (v_is_new or private.jsonb_has(payload, 'domain_ids'))
     and (case when private.jsonb_has(payload, 'domain_ids') then jsonb_array_length(payload->'domain_ids') else 0 end) = 0 then
    raise exception 'pebble_needs_domain' using errcode = 'P0001';
  end if;
  if v_is_new and v_emotion_id is null then
    raise exception 'pebble_needs_emotion' using errcode = 'P0001';
  end if;
  if v_is_new and ((payload->>'intensity') is null or (payload->>'positiveness') is null) then
    raise exception 'pebble_needs_valence' using errcode = 'P0001';
  end if;

  -- souls: existing ids ∪ inline creations
  if private.jsonb_has(payload, 'soul_ids') or private.jsonb_has(payload, 'new_souls') then
    select array_agg(val::uuid) into v_soul_ids
      from jsonb_array_elements_text(case when private.jsonb_has(payload, 'soul_ids') then payload->'soul_ids' else '[]'::jsonb end) val;
    v_soul_ids := coalesce(v_soul_ids, '{}');
    -- Ownership of the existing ids first, before any write.
    select s_id into v_bad_soul from unnest(v_soul_ids) s_id
     where not exists (select 1 from public.souls where id = s_id and user_id = v_user) limit 1;
    if v_bad_soul is not null then
      raise exception 'soul_not_owned' using errcode = '42501', detail = v_bad_soul::text;
    end if;
    for v_new in select * from jsonb_array_elements(case when private.jsonb_has(payload, 'new_souls') then payload->'new_souls' else '[]'::jsonb end) loop
      insert into public.souls (user_id, name) values (v_user, v_new.value->>'name') returning id into v_new_id;
      v_soul_ids := array_append(v_soul_ids, v_new_id);
    end loop;
  end if;

  -- collections: existing ids ∪ inline creations, then ownership
  if private.jsonb_has(payload, 'collection_ids') or private.jsonb_has(payload, 'new_collections') then
    select array_agg(val::uuid) into v_collection_ids
      from jsonb_array_elements_text(case when private.jsonb_has(payload, 'collection_ids') then payload->'collection_ids' else '[]'::jsonb end) val;
    v_collection_ids := coalesce(v_collection_ids, '{}');
    select c_id into v_bad_collection from unnest(v_collection_ids) c_id
     where not exists (select 1 from public.collections where id = c_id and user_id = v_user) limit 1;
    if v_bad_collection is not null then
      raise exception 'collection_not_owned' using errcode = '42501', detail = v_bad_collection::text;
    end if;
    for v_new in select * from jsonb_array_elements(case when private.jsonb_has(payload, 'new_collections') then payload->'new_collections' else '[]'::jsonb end) loop
      insert into public.collections (user_id, name) values (v_user, v_new.value->>'name') returning id into v_new_id;
      v_collection_ids := array_append(v_collection_ids, v_new_id);
    end loop;
  end if;

  if v_is_new then
    insert into public.pebbles (user_id, moment_id, emotion_id, secondary_emotion_id, intensity, positiveness, visibility, skin)
    values (
      v_user, v_moment_id,
      v_emotion_id,
      v_second_emotion_id,
      (payload->>'intensity')::smallint,
      (payload->>'positiveness')::smallint,
      -- Absent: the moment keeps its level, and the pebble says the same.
      coalesce(v_visibility, (select private.audience_as_visibility(m.audience) from public.moments m where m.id = v_moment_id)),
      payload->>'skin'
    )
    returning id into v_pebble_id;
  else
    update public.pebbles set
      emotion_id   = coalesce(v_emotion_id, emotion_id),
      -- A build that knows one emotion keeps the second it cannot see, unless
      -- it just made that one the main.
      secondary_emotion_id = case
        when v_has_emotions then v_second_emotion_id
        when v_emotion_id = secondary_emotion_id then null
        else secondary_emotion_id
      end,
      intensity    = coalesce((payload->>'intensity')::smallint, intensity),
      positiveness = coalesce((payload->>'positiveness')::smallint, positiveness),
      visibility   = coalesce(v_visibility, visibility),
      skin         = case when private.jsonb_has(payload, 'skin') then payload->>'skin' else skin end
    where id = v_pebble_id;
  end if;

  -- Carry the older builds' `visibility` over to the moment's audience. This is
  -- the only place that does. An edit that sends back the stored value changes
  -- nothing: an older build shows 'private' for a moment shared with named
  -- people, and must not turn it into "all my connections". An unknown value
  -- never gets here, the pebbles check refused it above.
  if v_visibility is not null and (v_is_new or v_visibility is distinct from v_old_visibility) then
    update public.moments
       set audience = private.visibility_as_audience(v_visibility), photos_shared = false
     where id = v_moment_id
       and (audience <> private.visibility_as_audience(v_visibility) or photos_shared);
    delete from public.moment_audience where moment_id = v_moment_id;
  end if;

  if private.jsonb_has(payload, 'cards') then
    delete from public.pebble_cards where pebble_id = v_pebble_id;
    for v_card in select * from jsonb_array_elements(payload->'cards') loop
      insert into public.pebble_cards (pebble_id, species_id, value, sort_order)
      values (v_pebble_id, (v_card.value->>'species_id')::uuid, v_card.value->>'value',
              coalesce((v_card.value->>'sort_order')::smallint, 0));
    end loop;
  end if;
  -- People belong to the moment; pebble_souls is its copy. A first completion
  -- takes the moment's people plus any sent: an older build always sends the
  -- key, and must not drop someone noted from a newer one. A later edit with the
  -- keys replaces both sets; without them, neither moves.
  if v_is_new then
    v_soul_ids := array(
      select ms.soul_id from public.moment_souls ms where ms.moment_id = v_moment_id
      union
      select s_id from unnest(v_soul_ids) s_id
    );
  end if;
  if v_soul_ids is not null then
    delete from public.moment_souls where moment_id = v_moment_id;
    insert into public.moment_souls (moment_id, soul_id) select distinct v_moment_id, s_id from unnest(v_soul_ids) s_id;
    delete from public.pebble_souls where pebble_id = v_pebble_id;
    insert into public.pebble_souls (pebble_id, soul_id) select distinct v_pebble_id, s_id from unnest(v_soul_ids) s_id;
  end if;
  if private.jsonb_has(payload, 'domain_ids') then
    delete from public.pebble_domains where pebble_id = v_pebble_id;
    insert into public.pebble_domains (pebble_id, domain_id)
    select v_pebble_id, (val::text)::uuid from jsonb_array_elements_text(payload->'domain_ids') val;
  end if;
  if v_collection_ids is not null then
    delete from public.collection_pebbles where pebble_id = v_pebble_id;
    insert into public.collection_pebbles (collection_id, pebble_id) select unnest(v_collection_ids), v_pebble_id;
  end if;

  -- karma: rewarded on the first completion, brought up on an edit (#1944).
  perform private.settle_pebble_karma(v_pebble_id);

  return v_pebble_id;
end;
$$;
revoke all on function public.complete_pebble(jsonb) from public, anon;
grant execute on function public.complete_pebble(jsonb) to authenticated;

-- set_moment_souls: copied from 20261228090000_moment_souls.sql; only the karma
-- block changed.
create or replace function public.set_moment_souls(p_moment_id uuid, p_soul_ids uuid[])
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user      uuid := auth.uid();
  v_bad_soul  uuid;
  v_pebble_id uuid;
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  if not exists (select 1 from public.moments m where m.id = p_moment_id and m.user_id = v_user) then
    raise exception 'moment_not_found' using errcode = 'P0002';
  end if;
  -- `found`, not a null test: a null id in the array is refused like any other.
  select s_id into v_bad_soul from unnest(p_soul_ids) s_id
   where not exists (select 1 from public.souls s where s.id = s_id and s.user_id = v_user) limit 1;
  if found then
    raise exception 'soul_not_owned' using errcode = '42501', detail = coalesce(v_bad_soul::text, 'null');
  end if;

  -- The same lock as complete_pebble, which writes both tables too.
  perform pg_advisory_xact_lock(hashtextextended('complete_pebble:' || p_moment_id::text || ':' || v_user::text, 0));

  delete from public.moment_souls where moment_id = p_moment_id;
  insert into public.moment_souls (moment_id, soul_id) select distinct p_moment_id, s_id from unnest(p_soul_ids) s_id;

  -- Locked, so a delete_pebble in progress is waited for and its pebble is then
  -- not found: no karma for a pebble that is gone.
  select p.id into v_pebble_id from public.pebbles p
   where p.moment_id = p_moment_id and p.user_id = v_user for update;
  if v_pebble_id is null then
    return;
  end if;

  delete from public.pebble_souls where pebble_id = v_pebble_id;
  insert into public.pebble_souls (pebble_id, soul_id) select distinct v_pebble_id, s_id from unnest(p_soul_ids) s_id;

  -- karma: people earn nothing, but an old pebble is brought up to the scale (#1944).
  perform private.settle_pebble_karma(v_pebble_id);
end;
$$;
revoke all on function public.set_moment_souls(uuid, uuid[]) from public, anon;
grant execute on function public.set_moment_souls(uuid, uuid[]) to authenticated;

-- save_moment: copied from 20261225090000_moment_audiences_photos.sql. New: the
-- lock on an edit, and the settlement before the return.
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
  v_pebble_id uuid;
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
    -- The same lock as complete_pebble, then the pebble, then the moment (#1944):
    -- words saved while the pebble is being completed are paid by one or the other.
    perform pg_advisory_xact_lock(hashtextextended('complete_pebble:' || v_id::text || ':' || v_user::text, 0));
    select p.id into v_pebble_id from public.pebbles p
     where p.moment_id = v_id and p.user_id = v_user for no key update;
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

  -- karma: a completed pebble told later earns the missing point (#1944).
  if v_pebble_id is not null then
    perform private.settle_pebble_karma(v_pebble_id);
  end if;

  return v_id;
end;
$$;
revoke all on function public.save_moment(jsonb) from public, anon;
grant execute on function public.save_moment(jsonb) to authenticated;
