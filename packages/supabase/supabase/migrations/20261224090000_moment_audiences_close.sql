-- Moment audiences, part 3: close the old reads, open the writer (#1849).
-- Spec: docs/superpowers/specs/2026-12-22-moment-audiences-design.md
--
-- A row policy cannot hide a column, so nobody reads another person's pebbles
-- or moments row any more: list_shared_moments and get_shared_moment are the
-- only cross-user readers of a moment. The web has read through them since
-- #1856; iOS and Android never read anyone else's.
--
-- The closed policies and set_moment_audience ship together on purpose. The
-- function writes 'private' on the pebble of a 'people' moment for installed
-- builds, and under the old policies every connection could read that.
--
-- Standing-rule check: purge_account and remove_connection are not re-emitted;
-- no emotion or domain inserts. moment_audience is already in
-- verify-account-purge.ts.

-- ---------------------------------------------------------------------------
-- 1. Owner-only rows.
-- ---------------------------------------------------------------------------
drop policy "pebbles_select" on public.pebbles;
create policy "pebbles_select" on public.pebbles
  for select to authenticated using (user_id = (select auth.uid()));

drop policy "moments_select" on public.moments;
create policy "moments_select" on public.moments
  for select to authenticated using (user_id = (select auth.uid()));

-- pebbles_select was its only caller.
drop function private.moment_is_hidden(uuid);

comment on column public.pebbles.visibility is
  'For installed builds only: a copy of the moment''s audience in the old three words, where people reads as private. It decides nothing. Who sees a moment is moments.audience.';

-- ---------------------------------------------------------------------------
-- 2. get_shared_pebble goes: it still gave the emotion away.
-- ---------------------------------------------------------------------------
-- get_shared_moment replaces it and accepts the same pebble ids.
drop function public.get_shared_pebble(uuid);

-- ---------------------------------------------------------------------------
-- 3. The writer.
-- ---------------------------------------------------------------------------
-- The only way to choose an audience, apart from the older builds' visibility
-- that complete_pebble carries. Everything is checked before the first write.
create function public.set_moment_audience(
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
  -- Until the photo policy and the admin view of a reported photo exist
  -- (part 4), no moment shares its photos.
  if coalesce(p_share_photos, false) then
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
     set audience = p_audience, photos_shared = false
   where id = p_moment_id and (audience <> p_audience or photos_shared);

  -- The whole set is replaced; rows that stay keep their created_at.
  delete from public.moment_audience
   where moment_id = p_moment_id and connection_id <> all (v_ids);
  insert into public.moment_audience (moment_id, connection_id)
  select p_moment_id, x from unnest(v_ids) x
  on conflict (moment_id, connection_id) do nothing;
end;
$$;
revoke all on function public.set_moment_audience(uuid, text, uuid[], boolean) from public, anon;
grant execute on function public.set_moment_audience(uuid, text, uuid[], boolean) to authenticated;
comment on function public.set_moment_audience(uuid, text, uuid[], boolean) is
  'Sets who sees one of the caller''s moments, replacing the previous choice whole. people needs at least one of the caller''s connections; the other levels take none. p_share_photos = true is refused (photos_not_available) until shared photos ship (#1849).';

-- ---------------------------------------------------------------------------
-- 4. report_content asks for the audience.
-- ---------------------------------------------------------------------------
-- Copied from 20261012090300 §2. New: both moment gates, and the shared photos
-- in the snapshot. `create or replace` keeps its grants.
create or replace function public.report_content(
  p_target_kind text,
  p_target_id   uuid,
  p_reason      text,
  p_detail      text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user     uuid := auth.uid();
  v_kind     text := p_target_kind;
  v_target   uuid := p_target_id;
  v_owner    uuid;
  v_snapshot jsonb;
  v_row      public.content_reports;
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;

  if v_kind not in ('moment', 'pebble', 'profile', 'glyph') then
    raise exception 'invalid_kind';
  end if;

  if p_reason not in ('sexual', 'violence', 'hate', 'harassment',
                      'self_harm', 'illegal', 'spam', 'impersonation', 'other') then
    raise exception 'invalid_reason';
  end if;

  -- The alias, for callers not yet migrated; removed with the web composer.
  -- A pebble id becomes its moment id, but only the owner's pebble and only on
  -- a moment shared with the reporter: a participant's pebble uuid must not be
  -- a way to learn its moment. Anything else leaves v_target null, which falls
  -- through to the single not_found below.
  if v_kind = 'pebble' then
    v_kind := 'moment';
    select p.moment_id into v_target
      from public.pebbles p
      join public.moments m on m.id = p.moment_id and m.user_id = p.user_id
     where p.id = p_target_id
       and private.moment_audience_includes(m.id);
  end if;

  -- The visibility gate, mirroring each kind's live read rule. A miss leaves
  -- v_owner null and falls through to the single not_found below.
  if v_kind = 'moment' then
    -- Taken-down content is not re-reportable, and success-vs-not_found must
    -- not reveal that a hidden moment still exists. Asks for the level alone,
    -- not can_read_moment: the owner arm is cannot_report_own's job, and the
    -- block predicate is left out on purpose (decision log, 2026-10-07).
    -- The snapshot names the photos only while they are shared: a moderator
    -- must see what the reporter saw, and nothing the owner kept back. Paths
    -- are built from the snap's own ids, as in list_shared_moments.
    select m.user_id,
           jsonb_build_object('name', m.name, 'description', m.description)
           || case when m.photos_shared then jsonb_build_object('photos', coalesce((
                select jsonb_agg(jsonb_build_object(
                         'id', s.id,
                         'storage_path', s.user_id::text || '/' || s.id::text)
                       order by s.sort_order asc nulls last, s.created_at asc)
                  from public.snaps s
                 where s.moment_id = m.id and s.user_id = m.user_id), '[]'::jsonb))
              else '{}'::jsonb end
      into v_owner, v_snapshot
      from public.moments m
     where m.id = v_target
       and m.hidden_at is null
       and private.moment_audience_includes(m.id);

  elsif v_kind = 'profile' then
    -- target_id is the profile's user_id: the public profile IS the user.
    select pr.user_id,
           jsonb_build_object('handle', pr.handle, 'display_name', pr.display_name)
      into v_owner, v_snapshot
      from public.profiles pr
     where pr.user_id = v_target
       and pr.public_profile = true;

  else
    select g.user_id,
           jsonb_build_object('name', g.name)
      into v_owner, v_snapshot
      from public.glyphs g
     where g.id = v_target
       and exists (
             select 1
               from public.glyph_submissions s
              where s.glyph_id = g.id
                and s.status = 'approved'
                and s.listed = true);
  end if;

  -- One slug for three cases: no such row, a row the reporter cannot see, and
  -- an OWNERLESS glyph. The third is why this tests v_owner rather than FOUND:
  -- purge_account anonymises a sold glyph to user_id = null, and its delisting
  -- pass only covers submissions the departing user submitted — so a glyph
  -- re-attributed by admin_attribute_glyph can survive as listed with a null
  -- owner. Selecting it yields v_owner = null, which lands here instead of
  -- violating target_user_id's not-null on insert.
  --
  -- Distinguishing the three would make this an existence oracle — feed it
  -- uuids, learn which secret moments exist. Same choice get_shared_moment
  -- makes by returning null for both.
  if v_owner is null then
    raise exception 'not_found';
  end if;

  if v_owner = v_user then
    raise exception 'cannot_report_own';
  end if;

  -- Idempotent on content_reports_open_unique. A second file is a success from
  -- the user's point of view — they reported it — so it returns the standing
  -- report rather than an error slug every client would have to special-case.
  insert into public.content_reports
    (reporter_id, target_kind, target_id, target_user_id, reason, detail, target_snapshot)
  values
    (v_user, v_kind, v_target, v_owner, p_reason,
     nullif(btrim(p_detail), ''), v_snapshot)
  on conflict (reporter_id, target_kind, target_id) where status = 'open'
  do nothing
  returning * into v_row;

  if v_row.id is null then
    select * into v_row
      from public.content_reports
     where reporter_id = v_user
       and target_kind = v_kind
       and target_id   = v_target
       and status      = 'open';
  end if;

  -- Projected keys only. target_user_id is deliberately excluded (standing
  -- rule: no cross-user identifier ever leaves an RPC), and so is the
  -- snapshot. created_at is whole-second UTC (standing timestamp rule).
  return jsonb_build_object(
    'id', v_row.id,
    'status', v_row.status,
    'created_at', to_char(v_row.created_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
  );
end;
$$;

-- ---------------------------------------------------------------------------
-- 5. The owner's screens read the audience.
-- ---------------------------------------------------------------------------
-- v_moments_full: copied verbatim from 20261214120000_pebble_skin.sql; only the
-- three last columns are new.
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
  m.photos_shared
from public.moments m;
comment on view public.v_moments_full is
  'The caller''s own moments, one row each. pebble is their pebble on it, null while uncompleted. voice is the voice note ({ id, storage_path, duration_ms }) or null (#1727). audience, audience_connection_ids and photos_shared say who it is shared with (#1849); what other people share is read through list_shared_moments.';
