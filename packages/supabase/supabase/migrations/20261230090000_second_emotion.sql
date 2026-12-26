-- A pebble can hold a second emotion (#1876).
-- Spec: docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md (N7)
--
-- emotion_id stays the main one, and the only one that statistics, achievements,
-- wraps and prompts count. The second is read by its owner alone, through the
-- two readers that feed a full stone: v_moments_full and path_moments. No
-- cross-user projection carries an emotion, and none is re-emitted here.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted
-- (the column goes with its pebble). No emotion or domain inserts, so
-- sync_achievement_catalog() is not re-run.

-- ---------------------------------------------------------------------------
-- 1. The column.
-- ---------------------------------------------------------------------------
-- emotion_id is not null, so the check also means: never a second without a main.
alter table public.pebbles
  add column secondary_emotion_id uuid references public.emotions(id),
  add constraint pebbles_secondary_emotion_differs check (secondary_emotion_id <> emotion_id);
create index pebbles_secondary_emotion_id_idx on public.pebbles (secondary_emotion_id)
  where secondary_emotion_id is not null;
comment on column public.pebbles.secondary_emotion_id is
  'The second emotion, or null. Never equal to emotion_id, the main one. Shown on the owner''s stone; no count reads it.';

-- ---------------------------------------------------------------------------
-- 2. complete_pebble takes one or two emotions.
-- ---------------------------------------------------------------------------
-- Copied from 20261228090000_moment_souls.sql; only the emotion lines are new.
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
  v_has_desc      boolean;
  v_cards         int;
  v_souls         int;
  v_domains       int;
  v_snaps         int;
  v_new_karma     int;
  v_old_karma     int;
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

  -- karma: D4, rewarded on the first completion; enrichment deltas after.
  -- The same block is in set_moment_souls: change both.
  select m.description is not null and m.description <> '' into v_has_desc from public.moments m where m.id = v_moment_id;
  select count(*) into v_cards   from public.pebble_cards   where pebble_id = v_pebble_id;
  select count(*) into v_souls   from public.pebble_souls   where pebble_id = v_pebble_id;
  select count(*) into v_domains from public.pebble_domains where pebble_id = v_pebble_id;
  select count(*) into v_snaps   from public.snaps          where moment_id = v_moment_id;
  v_new_karma := public.compute_karma_delta(v_has_desc, v_cards, v_souls, v_domains, v_snaps);

  if v_is_new then
    insert into public.karma_events (user_id, delta, reason, ref_id)
    values (v_user, v_new_karma, 'pebble_created', v_pebble_id);
  else
    select coalesce(sum(delta), 0) into v_old_karma
      from public.karma_events where ref_id = v_pebble_id and user_id = v_user;
    if v_new_karma <> v_old_karma then
      insert into public.karma_events (user_id, delta, reason, ref_id)
      values (v_user, v_new_karma - v_old_karma, 'pebble_enriched', v_pebble_id);
    end if;
  end if;

  return v_pebble_id;
end;
$$;
revoke all on function public.complete_pebble(jsonb) from public, anon;
grant execute on function public.complete_pebble(jsonb) to authenticated;
comment on function public.complete_pebble(jsonb) is
  'Creates or edits the caller''s pebble on one of their moments. emotion_ids holds one or two ids, main first, and replaces both emotions: one id clears the second. emotion_id alone, from builds that know one emotion, sets the main and keeps the second, unless the two are now equal: the second is then cleared. With both keys, emotion_ids wins. A null emotion_ids counts as absent. Refused: an empty list (pebble_needs_emotion), more than two (too_many_emotions), the same one twice (duplicate_emotion), a null entry or anything but a list (invalid_payload).';

-- ---------------------------------------------------------------------------
-- 3. The owner's readers return the second beside the main.
-- ---------------------------------------------------------------------------
-- v_moments_full: copied from 20261228090000_moment_souls.sql; new inside pebble:
-- secondary_emotion_id and secondary_emotion.
create or replace view public.v_moments_full
with (security_invoker = true) as
select
  m.id, m.user_id, m.name, m.description, m.happened_at, m.hidden_at, m.created_at, m.updated_at,
  coalesce((
    select jsonb_agg(jsonb_build_object('id', sn.id, 'storage_path', sn.storage_path, 'sort_order', sn.sort_order)
                     order by sn.sort_order)
      from public.snaps sn where sn.moment_id = m.id), '[]'::jsonb) as snaps,
  (
    select jsonb_build_object(
      'id', p.id,
      'emotion_id', p.emotion_id,
      'secondary_emotion_id', p.secondary_emotion_id,
      'intensity', p.intensity,
      'positiveness', p.positiveness,
      'visibility', p.visibility,
      'created_at', p.created_at,
      'updated_at', p.updated_at,
      'skin', p.skin,
      'emotion', jsonb_build_object('id', e.id, 'slug', e.slug, 'name', e.name, 'color', e.color),
      'secondary_emotion', case when e2.id is null then null else jsonb_build_object('id', e2.id, 'slug', e2.slug, 'name', e2.name, 'color', e2.color) end,
      'glyph', public.resolve_pebble_glyph(p.id),
      'cards', coalesce((select jsonb_agg(jsonb_build_object('id', pc.id, 'species_id', pc.species_id, 'value', pc.value, 'sort_order', pc.sort_order) order by pc.sort_order)
                          from public.pebble_cards pc where pc.pebble_id = p.id), '[]'::jsonb),
      'souls', coalesce((select jsonb_agg(jsonb_build_object('id', s.id, 'name', s.name) order by s.name)
                          from public.pebble_souls ps join public.souls s on s.id = ps.soul_id where ps.pebble_id = p.id), '[]'::jsonb),
      'domains', coalesce((select jsonb_agg(jsonb_build_object('id', d.id, 'slug', d.slug, 'name', d.name, 'label', d.label) order by d.slug)
                          from public.pebble_domains pd join public.domains d on d.id = pd.domain_id where pd.pebble_id = p.id), '[]'::jsonb),
      'collections', coalesce((select jsonb_agg(jsonb_build_object('id', c.id, 'name', c.name, 'glyph_id', c.glyph_id) order by c.name)
                          from public.collection_pebbles cp join public.collections c on c.id = cp.collection_id where cp.pebble_id = p.id), '[]'::jsonb)
    )
    from public.pebbles p
    join public.emotions e on e.id = p.emotion_id
    left join public.emotions e2 on e2.id = p.secondary_emotion_id
    where p.moment_id = m.id and p.user_id = (select auth.uid())
  ) as pebble,
  (
    select jsonb_build_object('id', vn.id, 'storage_path', vn.storage_path, 'duration_ms', vn.duration_ms)
      from public.voice_notes vn where vn.moment_id = m.id
  ) as voice,
  m.audience,
  coalesce((
    select array_agg(ma.connection_id order by ma.created_at, ma.connection_id)
      from public.moment_audience ma where ma.moment_id = m.id), '{}'::uuid[]) as audience_connection_ids,
  m.photos_shared,
  coalesce((select jsonb_agg(jsonb_build_object('id', s.id, 'name', s.name) order by s.name)
              from public.moment_souls ms join public.souls s on s.id = ms.soul_id where ms.moment_id = m.id), '[]'::jsonb) as souls
from public.moments m;
comment on view public.v_moments_full is
  'The caller''s own moments, one row each. pebble is their pebble on it, null while uncompleted; pebble.emotion is the main emotion and pebble.secondary_emotion the second, or null (#1876). voice is the voice note ({ id, storage_path, duration_ms }) or null (#1727). audience, audience_connection_ids and photos_shared say who it is shared with (#1849); what other people share is read through list_shared_moments. souls is who was there ([{ id, name }] by name, [] for nobody), with or without a pebble (#1871).';

-- path_moments: copied from 20261214120000_pebble_skin.sql; new inside pebble:
-- secondary_emotion.
create or replace function public.path_moments()
returns table (
  id uuid, name text, happened_at timestamptz, created_at timestamptz,
  first_snap_path text, pebble jsonb, has_voice boolean, excerpt text
)
language sql
security invoker
stable
set search_path = public
as $$
  select
    m.id, m.name, m.happened_at, m.created_at,
    (select s.storage_path from public.snaps s where s.moment_id = m.id
      order by s.sort_order asc nulls last, s.created_at asc limit 1) as first_snap_path,
    (select jsonb_build_object(
        'id', p.id, 'intensity', p.intensity, 'positiveness', p.positiveness, 'visibility', p.visibility,
        'skin', p.skin,
        'emotion', case when e.id is null then null else jsonb_build_object('id', e.id, 'slug', e.slug, 'name', e.name) end,
        'secondary_emotion', case when e2.id is null then null else jsonb_build_object('id', e2.id, 'slug', e2.slug, 'name', e2.name) end,
        'glyph', public.resolve_pebble_glyph(p.id),
        'souls', coalesce((
          select jsonb_agg(jsonb_build_object('id', so.id, 'name', so.name, 'glyph_id', so.glyph_id) order by so.name)
          from public.pebble_souls ps join public.souls so on so.id = ps.soul_id
          where ps.pebble_id = p.id), '[]'::jsonb))
       from public.pebbles p left join public.emotions e on e.id = p.emotion_id
         left join public.emotions e2 on e2.id = p.secondary_emotion_id
      where p.moment_id = m.id and p.user_id = (select auth.uid())) as pebble,
    exists (select 1 from public.voice_notes vn where vn.moment_id = m.id) as has_voice,
    private.excerpt(m.description, 160) as excerpt
  from public.moments m
  where m.user_id = (select auth.uid())
  order by m.happened_at desc;
$$;
revoke all on function public.path_moments() from public, anon;
grant execute on function public.path_moments() to authenticated;
comment on function public.path_moments() is
  'The caller''s timeline, newest happened_at first. A null pebble is an uncompleted moment; pebble.emotion is the main emotion and pebble.secondary_emotion the second, or null (#1876); pebble.souls lists its souls ordered by name (#1121); has_voice is true when the moment carries a voice note (#1727); excerpt is the description cut by private.excerpt(description, 160), null without one (#1742).';
