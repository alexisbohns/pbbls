-- Moment audiences, part 1: the read path (#1849).
-- Spec: docs/superpowers/specs/2026-12-22-moment-audiences-design.md
--
-- Who sees something becomes a property of the MOMENT (moments.audience).
-- pebbles.visibility stays for installed builds, which read and write it;
-- complete_pebble carries what they write over to the audience.
--
-- Additive: no existing policy or reader changes here. Until part 3
-- (set_moment_audience, owner-only pebbles_select and moments_select) nothing
-- can write 'people' or photos_shared = true. Writing 'private' on the pebble
-- of a 'people' moment is only safe once those policies are closed.
--
-- Standing-rule check: purge_account is not re-emitted. moment_audience holds
-- no user id and cascades from both moments and connections;
-- verify-account-purge.ts asserts it from both sides.

-- ---------------------------------------------------------------------------
-- 1. Columns and table.
-- ---------------------------------------------------------------------------
alter table public.moments
  add column audience text not null default 'secret'
    check (audience in ('secret', 'people', 'connections', 'public')),
  add column photos_shared boolean not null default false;
comment on column public.moments.audience is
  'Who sees the moment: secret (its owner), people (the connections named in moment_audience), connections (all of the owner''s), public (anyone with the link). Written by RPCs only.';
comment on column public.moments.photos_shared is
  'True when the moment''s photos are shown to the people the moment is shared with. Never wider than audience. Written by RPCs only.';

alter table public.profiles
  add column default_share_photos boolean;
comment on column public.profiles.default_share_photos is
  'The person''s usual answer to "share the photo too". Null: never asked. Preselects a switch; the database never acts on it.';

create table public.moment_audience (
  id            uuid primary key default gen_random_uuid(),
  moment_id     uuid not null references public.moments(id) on delete cascade,
  connection_id uuid not null references public.connections(id) on delete cascade,
  created_at    timestamptz not null default now(),
  unique (moment_id, connection_id)
);
create index moment_audience_connection_idx on public.moment_audience (connection_id);
comment on table public.moment_audience is
  'The connections a moment with audience = people is shared with. Readable by the moment''s owner only: a recipient never learns who else was picked. Removing or blocking a connection cascades here.';

alter table public.moment_audience enable row level security;
create policy "moment_audience_select" on public.moment_audience
  for select to authenticated using (private.owns_moment(moment_id));
-- No write policy, and no write grant either: RPCs are the only writers.
revoke all on public.moment_audience from anon, authenticated;
grant select on public.moment_audience to authenticated;

-- ---------------------------------------------------------------------------
-- 2. The two vocabularies.
-- ---------------------------------------------------------------------------
-- 'people' reads as 'private' on an older build: it shows "Connections", which
-- overstates the audience rather than claiming the moment is secret.
create function private.audience_as_visibility(p_audience text)
returns text
language sql
immutable
set search_path = ''
as $$
  select case p_audience when 'people' then 'private' when 'connections' then 'private' else p_audience end
$$;
create function private.visibility_as_audience(p_visibility text)
returns text
language sql
immutable
set search_path = ''
as $$
  select case p_visibility when 'private' then 'connections' else p_visibility end
$$;
revoke all on function private.audience_as_visibility(text) from public, anon;
revoke all on function private.visibility_as_audience(text) from public, anon;

-- ---------------------------------------------------------------------------
-- 3. Backfill from the owner's own pebble. Not an edit: updated_at stays.
-- ---------------------------------------------------------------------------
alter table public.moments disable trigger moments_updated_at;
update public.moments m
   set audience = private.visibility_as_audience(p.visibility)
  from public.pebbles p
 where p.moment_id = m.id
   and p.user_id = m.user_id
   and p.visibility <> 'secret';
alter table public.moments enable trigger moments_updated_at;

-- ---------------------------------------------------------------------------
-- 4. The owner does not write the audience directly.
-- ---------------------------------------------------------------------------
-- Same shape and exemption as enforce_moment_moderation_columns: definer
-- functions run as their owner and pass. moments_insert is open to the owner
-- too, so a new row is held to the defaults.
create function public.enforce_moment_audience_columns()
returns trigger
language plpgsql
set search_path = public
as $$
begin
  if current_user not in ('authenticated', 'anon') then return new; end if;
  if tg_op = 'INSERT' then
    if new.audience = 'secret' and not new.photos_shared then return new; end if;
  elsif new.audience is not distinct from old.audience
        and new.photos_shared is not distinct from old.photos_shared then
    return new;
  end if;
  raise exception 'moments_audience_column'
    using hint = 'audience and photos_shared are written by RPCs, not directly.';
end;
$$;
create trigger moments_audience_guard
  before insert or update of audience, photos_shared on public.moments
  for each row execute function public.enforce_moment_audience_columns();

-- ---------------------------------------------------------------------------
-- 5. The predicate.
-- ---------------------------------------------------------------------------
-- The level alone: no owner arm, no moderation, no block. report_content needs
-- it without the block test (decision log, 2026-10-07).
create function private.moment_audience_includes(p_moment_id uuid)
returns boolean
language sql
security definer
stable
set search_path = ''
as $$
  select exists (
    select 1 from public.moments m
     where m.id = p_moment_id
       and case m.audience
             when 'public' then true
             when 'connections' then exists (
               select 1 from public.connections c
                where c.user_a = least((select auth.uid()), m.user_id)
                  and c.user_b = greatest((select auth.uid()), m.user_id))
             when 'people' then exists (
               select 1 from public.moment_audience ma
                 join public.connections c on c.id = ma.connection_id
                where ma.moment_id = m.id
                  and c.user_a = least((select auth.uid()), m.user_id)
                  and c.user_b = greatest((select auth.uid()), m.user_id))
             else false
           end
  );
$$;
revoke all on function private.moment_audience_includes(uuid) from public, anon;

-- The single definition of "may the caller see this moment". False, never null,
-- for an unknown id.
create function private.can_read_moment(p_moment_id uuid)
returns boolean
language sql
security definer
stable
set search_path = ''
as $$
  select exists (
    select 1 from public.moments m
     where m.id = p_moment_id
       and (
         m.user_id = (select auth.uid())
         or (
           m.hidden_at is null
           and not private.is_blocked_with(m.user_id)
           and private.moment_audience_includes(m.id)
         )
       )
  );
$$;
revoke all on function private.can_read_moment(uuid) from public, anon;

-- ---------------------------------------------------------------------------
-- 6. Writers: complete_pebble carries `visibility`, delete_pebble ends the share.
-- ---------------------------------------------------------------------------
-- complete_pebble: copied from 20261214120000_pebble_skin.sql. New: the two
-- visibility variables, the default on insert, and the carry.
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
  if v_soul_ids is not null then
    delete from public.pebble_souls where pebble_id = v_pebble_id;
    insert into public.pebble_souls (pebble_id, soul_id) select v_pebble_id, unnest(v_soul_ids);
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

-- delete_pebble: copied from 20261012090100_moments_split_writers.sql. New: the
-- moment returns to secret. `create or replace` keeps its grants.
create or replace function public.delete_pebble(p_pebble_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_user  uuid := auth.uid();
  v_total int;
  v_moment uuid;
begin
  if not exists (select 1 from public.pebbles where id = p_pebble_id and user_id = v_user) then
    -- Historical sentence kept for compatibility: existing clients match on it.
    raise exception 'Pebble not found or access denied';
  end if;
  select coalesce(sum(delta), 0) into v_total from public.karma_events where ref_id = p_pebble_id and user_id = v_user;
  if v_total > 0 then
    insert into public.karma_events (user_id, delta, reason, ref_id) values (v_user, -v_total, 'pebble_deleted', p_pebble_id);
  end if;
  delete from public.pebbles where id = p_pebble_id returning moment_id into v_moment;
  -- The share ends with the pebble, as it always has. Only on the caller's own
  -- moment: a participant who removes their pebble must not close the owner's.
  update public.moments set audience = 'secret', photos_shared = false
   where id = v_moment and user_id = v_user and (audience <> 'secret' or photos_shared);
  delete from public.moment_audience ma using public.moments m
   where ma.moment_id = v_moment and m.id = ma.moment_id and m.user_id = v_user;
end;
$$;

-- ---------------------------------------------------------------------------
-- 7. What a connection shares with the caller.
-- ---------------------------------------------------------------------------
-- An explicit projection, never the row. It carries nothing of the pebble
-- (emotion, valence, glyph, cards), nor the souls and collections.
-- photos is a list with an author on each so that participants' photos can
-- arrive later without an app update; today it holds the owner's only.
-- storage_path holds the owner's id: a bounded exception to "never return
-- user_id", since both sides already read both ids on their connections row.
-- Never copy it into anything anon can call. It is built from the snap's own
-- ids because the stored path is client-supplied and unchecked.
create function public.list_shared_moments(
  p_connection_id uuid,
  p_before        timestamptz default null,
  p_before_id     uuid default null,
  p_limit         int default 30
)
returns jsonb
language plpgsql
security definer
stable
set search_path = public
as $$
declare
  v_user   uuid := auth.uid();
  v_peer   uuid;
  v_name   text;
  v_result jsonb;
begin
  if v_user is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;
  select case when c.user_a = v_user then c.user_b else c.user_a end into v_peer
    from public.connections c
   where c.id = p_connection_id and v_user in (c.user_a, c.user_b);
  if v_peer is null then
    raise exception 'not_found' using errcode = 'P0002';
  end if;
  select pr.display_name into v_name from public.profiles pr where pr.user_id = v_peer;

  -- Paged on whole seconds, the precision the payload carries: a cursor read
  -- back from it and compared with the raw column would skip rows.
  with page as (
    select m.id, m.name, m.description, m.audience, m.photos_shared,
           date_trunc('second', m.happened_at) as happened_at
      from public.moments m
     where m.user_id = v_peer
       and m.audience <> 'secret'
       and (p_before is null
            or (date_trunc('second', m.happened_at), m.id) < (date_trunc('second', p_before), p_before_id))
       -- A bare date would tell the reader that something was kept back.
       and (nullif(btrim(m.name), '') is not null
            or nullif(btrim(m.description), '') is not null
            or (m.photos_shared and exists (
                  select 1 from public.snaps s where s.moment_id = m.id and s.user_id = m.user_id)))
       and private.can_read_moment(m.id)
     order by date_trunc('second', m.happened_at) desc, m.id desc
     limit least(greatest(coalesce(p_limit, 30), 1), 50)
  )
  select coalesce(jsonb_agg(jsonb_build_object(
    'id', page.id,
    'name', page.name,
    'description', page.description,
    'happened_at', to_char(page.happened_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'),
    'shared_as', case page.audience when 'people' then 'you' else page.audience end,
    'photos', case when page.photos_shared then coalesce((
        select jsonb_agg(jsonb_build_object(
                 'id', s.id,
                 'storage_path', s.user_id::text || '/' || s.id::text,
                 'author', jsonb_build_object('display_name', v_name))
               order by s.sort_order asc nulls last, s.created_at asc)
          from public.snaps s
         where s.moment_id = page.id and s.user_id = v_peer), '[]'::jsonb)
      else '[]'::jsonb end
  ) order by page.happened_at desc, page.id desc), '[]'::jsonb)
  into v_result
  from page;
  return v_result;
end;
$$;
revoke all on function public.list_shared_moments(uuid, timestamptz, uuid, int) from public, anon;
grant execute on function public.list_shared_moments(uuid, timestamptz, uuid, int) to authenticated;
comment on function public.list_shared_moments(uuid, timestamptz, uuid, int) is
  'The moments one connection shares with the caller, newest first, at most 50. Page with the last item''s happened_at and id. not_found when the caller is not part of the connection (#1849).';

-- ---------------------------------------------------------------------------
-- 8. The public link.
-- ---------------------------------------------------------------------------
-- Replaces get_shared_pebble, which part 3 drops: it still gives the emotion
-- away. Takes a moment id, or a pebble id so that links already sent keep
-- opening. Anon-callable: never add user_id or a storage path. No block test:
-- a link also opens signed out (decision log, 2026-10-07).
create function public.get_shared_moment(p_id uuid)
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
    'happened_at', to_char(m.happened_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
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
revoke all on function public.get_shared_moment(uuid) from public;
grant execute on function public.get_shared_moment(uuid) to anon, authenticated;
comment on function public.get_shared_moment(uuid) is
  'The public-link projection of a moment, by moment id or by its owner''s pebble id. Null for anything that is not public, unknown ids included (#1849).';

-- ---------------------------------------------------------------------------
-- 9. The backfill holds, or the migration rolls back.
-- ---------------------------------------------------------------------------
do $$
declare
  v_bad int;
begin
  select count(*) into v_bad
    from public.moments m
    left join public.pebbles p on p.moment_id = m.id and p.user_id = m.user_id
   where m.audience is distinct from private.visibility_as_audience(coalesce(p.visibility, 'secret'))
      or m.photos_shared;
  if v_bad > 0 then
    raise exception 'moment audiences: % moments disagree with their pebble', v_bad;
  end if;
end;
$$;
