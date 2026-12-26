-- People belong to the moment (#1871).
-- Spec: docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md
--
-- Who was there is a question about the moment, so it can be answered on one
-- that never becomes a pebble. moment_souls holds the answer; pebble_souls
-- becomes its copy, kept for the readers that count people on pebbles (path,
-- wraps, prompts, analytics). The two RPCs that write people, set_moment_souls
-- and complete_pebble, write the same set to both. Nothing enforces it below
-- them; 20261228091000 repairs what calls in flight during this migration leave.
--
-- People are the owner's own filing: they enter no cross-user projection.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted.
-- moment_souls holds no user id and cascades from both moments and souls;
-- verify-account-purge.ts asserts it. No emotion or domain inserts.

-- ---------------------------------------------------------------------------
-- 1. The table.
-- ---------------------------------------------------------------------------
create table public.moment_souls (
  moment_id  uuid not null references public.moments(id) on delete cascade,
  soul_id    uuid not null references public.souls(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (moment_id, soul_id)
);
create index moment_souls_soul_idx on public.moment_souls (soul_id);
comment on table public.moment_souls is
  'Who was there: the owner''s souls on one of their moments, pebble or not. Readable by the moment''s owner only. Written by set_moment_souls and complete_pebble.';

alter table public.moment_souls enable row level security;
create policy "moment_souls_select" on public.moment_souls
  for select to authenticated using (private.owns_moment(moment_id));
-- No write policy, and no write grant either: RPCs are the only writers.
revoke all on public.moment_souls from anon, authenticated;
grant select on public.moment_souls to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Backfill from the owner's own pebble.
-- ---------------------------------------------------------------------------
-- The lock comes first and at full strength: section 3 needs access exclusive
-- anyway, and upgrading to it could deadlock with a call in flight. It waits for
-- open writers, and the insert, a later statement, sees what they committed. One
-- block, because a bare LOCK TABLE is refused outside a transaction block.
-- Only souls of the pebble's own user: the old insert policy never checked the
-- soul, so a row naming someone else's could exist. Such rows stay where they are.
do $$
begin
  lock table public.pebble_souls in access exclusive mode;
  insert into public.moment_souls (moment_id, soul_id)
  select distinct p.moment_id, ps.soul_id
    from public.pebble_souls ps
    join public.pebbles p on p.id = ps.pebble_id
    join public.moments m on m.id = p.moment_id and m.user_id = p.user_id
    join public.souls   s on s.id = ps.soul_id  and s.user_id = p.user_id;
end;
$$;

-- ---------------------------------------------------------------------------
-- 3. pebble_souls is a copy: no client writes it.
-- ---------------------------------------------------------------------------
drop policy "pebble_souls_insert" on public.pebble_souls;
drop policy "pebble_souls_delete" on public.pebble_souls;
-- update never had a policy; its grant goes too, so all three answer 42501.
revoke insert, update, delete on public.pebble_souls from anon, authenticated;
comment on table public.pebble_souls is
  'A copy of moment_souls for the pebble on that moment, for the readers that count people on pebbles. Written by set_moment_souls and complete_pebble only.';

-- ---------------------------------------------------------------------------
-- 4. The writer.
-- ---------------------------------------------------------------------------
-- Everything is checked before the first write. A null or empty array clears.
create function public.set_moment_souls(p_moment_id uuid, p_soul_ids uuid[])
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user      uuid := auth.uid();
  v_bad_soul  uuid;
  v_pebble_id uuid;
  v_has_desc  boolean;
  v_cards     int;
  v_souls     int;
  v_domains   int;
  v_snaps     int;
  v_new_karma int;
  v_old_karma int;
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

  -- karma: the enrichment delta. The same block is in complete_pebble: change both.
  select m.description is not null and m.description <> '' into v_has_desc from public.moments m where m.id = p_moment_id;
  select count(*) into v_cards   from public.pebble_cards   where pebble_id = v_pebble_id;
  select count(*) into v_souls   from public.pebble_souls   where pebble_id = v_pebble_id;
  select count(*) into v_domains from public.pebble_domains where pebble_id = v_pebble_id;
  select count(*) into v_snaps   from public.snaps          where moment_id = p_moment_id;
  v_new_karma := public.compute_karma_delta(v_has_desc, v_cards, v_souls, v_domains, v_snaps);
  select coalesce(sum(delta), 0) into v_old_karma
    from public.karma_events where ref_id = v_pebble_id and user_id = v_user;
  if v_new_karma <> v_old_karma then
    insert into public.karma_events (user_id, delta, reason, ref_id)
    values (v_user, v_new_karma - v_old_karma, 'pebble_enriched', v_pebble_id);
  end if;
end;
$$;
revoke all on function public.set_moment_souls(uuid, uuid[]) from public, anon;
grant execute on function public.set_moment_souls(uuid, uuid[]) to authenticated;
comment on function public.set_moment_souls(uuid, uuid[]) is
  'Sets who was there on one of the caller''s moments, replacing the previous set whole; null or empty clears it. When the caller has a pebble on the moment, its copy and its karma follow.';

-- ---------------------------------------------------------------------------
-- 5. complete_pebble writes both.
-- ---------------------------------------------------------------------------
-- Copied from 20261223090000_moment_audiences_read_path.sql. New: a first
-- completion starts from the moment's people, and both tables take the set.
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
  if v_is_new and (payload->>'emotion_id') is null then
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
    insert into public.pebbles (user_id, moment_id, emotion_id, intensity, positiveness, visibility, skin)
    values (
      v_user, v_moment_id,
      (payload->>'emotion_id')::uuid,
      (payload->>'intensity')::smallint,
      (payload->>'positiveness')::smallint,
      -- Absent: the moment keeps its level, and the pebble says the same.
      coalesce(v_visibility, (select private.audience_as_visibility(m.audience) from public.moments m where m.id = v_moment_id)),
      payload->>'skin'
    )
    returning id into v_pebble_id;
  else
    update public.pebbles set
      emotion_id   = coalesce((payload->>'emotion_id')::uuid, emotion_id),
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

-- ---------------------------------------------------------------------------
-- 6. The owner's screens read the people.
-- ---------------------------------------------------------------------------
-- v_moments_full: copied verbatim from 20261224090000_moment_audiences_close.sql;
-- only the last column is new. Every table it reads is behind owner-only RLS.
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
      'intensity', p.intensity,
      'positiveness', p.positiveness,
      'visibility', p.visibility,
      'created_at', p.created_at,
      'updated_at', p.updated_at,
      'skin', p.skin,
      'emotion', jsonb_build_object('id', e.id, 'slug', e.slug, 'name', e.name, 'color', e.color),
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
  'The caller''s own moments, one row each. pebble is their pebble on it, null while uncompleted. voice is the voice note ({ id, storage_path, duration_ms }) or null (#1727). audience, audience_connection_ids and photos_shared say who it is shared with (#1849); what other people share is read through list_shared_moments. souls is who was there ([{ id, name }] by name, [] for nobody), with or without a pebble (#1871).';
