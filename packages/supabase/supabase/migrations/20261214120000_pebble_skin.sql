-- Moment objects, foundations (#1742): a pebble stores its card model.
--
-- pebbles.skin is a presentation slug (classic, instant, old-print, tag, telegram,
-- cassette). Null means the classic card; any slug is accepted and readers
-- tolerate unknown values, so no check constraint.
--
-- complete_pebble: absent or null `skin` keeps the stored value (private.jsonb_has),
-- so Android and web, which never send it, cannot lose a stored skin.
-- path_moments gains `excerpt` (last) and pebble.skin; v_moments_full gains
-- pebble.skin. Every re-emitted body is copied from its latest emission; only the
-- skin / excerpt lines are new.

alter table public.pebbles add column skin text;
comment on column public.pebbles.skin is
  'Presentation slug of the pebble''s card model (classic, instant, old-print, tag, telegram, cassette). Null means the classic card; readers tolerate unknown values and draw classic.';

-- private.excerpt: whitespace collapsed to single spaces and trimmed; null when
-- empty; when longer than max_chars, cut on the last word boundary within
-- max_chars (a space at max_chars + 1 counts: the word ends exactly at the limit),
-- or at max_chars characters when there is none.
--
-- Whitespace is ASCII only: space, tab, newline, carriage return, form feed and
-- vertical tab. A no-break space (U+00A0) or any other Unicode space is an
-- ordinary character. Counting is in code points (left, char_length, strpos,
-- reverse), never bytes; a cut with no space may split a multi-code-point
-- grapheme (a flag, a skin-tone sequence). The iOS MomentExcerpt.make mirrors
-- this rule exactly; change both together.
--
-- Escapes: the pattern and the trim set are E'' strings, so they read the same
-- whatever standard_conforming_strings says. E'[ \\t\\n\\r\\f\\v]+' hands the
-- regex engine the text [ \t\n\r\f\v]+ ; in an ARE, backslash stays special
-- inside a bracket expression and the character-entry escapes \t \n \r \f \v
-- (vertical tab, as in C) are recognised there, so the class is exactly the six
-- characters, unlike \s, whose meaning follows the locale. The trim set spells
-- vertical tab as \x0B because an E'' string has no \v escape (E'\v' is 'v').
create or replace function private.excerpt(source text, max_chars int)
returns text
language sql
immutable
strict
set search_path = ''
as $$
  with c as (select nullif(btrim(regexp_replace(source, E'[ \\t\\n\\r\\f\\v]+', ' ', 'g'), E' \t\n\r\f\x0B'), '') as s)
  select case
    when c.s is null or max_chars < 1 then null
    when char_length(c.s) <= max_chars then c.s
    when strpos(left(c.s, max_chars + 1), ' ') = 0 then left(c.s, max_chars)
    else rtrim(left(c.s, max_chars + 1 - strpos(reverse(left(c.s, max_chars + 1)), ' ')))
  end
  from c
$$;
revoke all on function private.excerpt(text, int) from public, anon;
grant execute on function private.excerpt(text, int) to authenticated;

-- complete_pebble: copied verbatim from 20261012090100_moments_split_writers.sql:134;
-- only the insert's and the update's `skin` are new.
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

  select id into v_pebble_id from public.pebbles where moment_id = v_moment_id and user_id = v_user;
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
      coalesce(payload->>'visibility', 'secret'),
      payload->>'skin'
    )
    returning id into v_pebble_id;
  else
    update public.pebbles set
      emotion_id   = coalesce((payload->>'emotion_id')::uuid, emotion_id),
      intensity    = coalesce((payload->>'intensity')::smallint, intensity),
      positiveness = coalesce((payload->>'positiveness')::smallint, positiveness),
      visibility   = coalesce(payload->>'visibility', visibility),
      skin         = case when private.jsonb_has(payload, 'skin') then payload->>'skin' else skin end
    where id = v_pebble_id;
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

-- path_moments: copied verbatim from 20261208001331_voice_notes_readers.sql:57;
-- only `excerpt` (last column) and pebble.skin are new. A `returns table` change
-- needs drop + create; grants and comment are re-stated.
drop function public.path_moments();
create function public.path_moments()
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
        'glyph', public.resolve_pebble_glyph(p.id),
        'souls', coalesce((
          select jsonb_agg(jsonb_build_object('id', so.id, 'name', so.name, 'glyph_id', so.glyph_id) order by so.name)
          from public.pebble_souls ps join public.souls so on so.id = ps.soul_id
          where ps.pebble_id = p.id), '[]'::jsonb))
       from public.pebbles p left join public.emotions e on e.id = p.emotion_id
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
  'The caller''s timeline, newest happened_at first. A null pebble is an uncompleted moment; pebble.souls lists its souls ordered by name (#1121); has_voice is true when the moment carries a voice note (#1727); excerpt is the description cut by private.excerpt(description, 160), null without one (#1742).';

-- v_moments_full: copied verbatim from 20261208001331_voice_notes_readers.sql:13
-- (every column keeps its name, type and order); only pebble.skin is new.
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
  ) as voice
from public.moments m;
revoke all on public.v_moments_full from public, anon;
grant select on public.v_moments_full to authenticated;
comment on view public.v_moments_full is
  'One row per readable moment. pebble is the CALLER''s pebble on that moment: null means uncompleted on the caller''s own moments and not yours on a connection''s moment. snaps is empty on cross-user rows because snaps_select is owner-only (v1 policy, 20260411000001). voice is the moment''s voice note ({ id, storage_path, duration_ms }) or null; it is null on cross-user rows because voice_notes_select is owner-only (#1727).';

-- private.excerpt assertions: a failure rolls the migration back. Every
-- comparison is null-safe (is distinct from, or an explicit null guard), so a
-- null result raises instead of passing. Non-ASCII inputs are built with chr()
-- so the block reads the same whatever standard_conforming_strings says.
do $$
declare
  v_long  text := btrim(repeat('pebbles in the river ', 20));
  v_flags text := repeat(chr(127467) || chr(127479), 100);
  v_out   text;
begin
  if private.excerpt(null, 160) is not null then
    raise exception 'excerpt: null source must give null';
  end if;
  if private.excerpt('   ', 160) is not null then
    raise exception 'excerpt: blank source must give null';
  end if;
  if private.excerpt(E' \n\t\r\f\x0B ', 160) is not null then
    raise exception 'excerpt: whitespace-only source must give null';
  end if;

  -- 400-odd characters: at most 160, a prefix of the source, ending on a whole word.
  v_out := private.excerpt(v_long, 160);
  if v_out is null
     or char_length(v_long) < 400
     or char_length(v_out) > 160
     or left(v_long, char_length(v_out)) is distinct from v_out
     or substr(v_long, char_length(v_out) + 1, 1) is distinct from ' '
     or v_out is distinct from btrim(v_out) then
    raise exception 'excerpt: long sentence gave %', v_out;
  end if;

  -- A word ending exactly at the limit is kept whole.
  if private.excerpt(repeat('a', 160) || ' b', 160) is distinct from repeat('a', 160) then
    raise exception 'excerpt: a word ending at the limit must be kept';
  end if;
  -- The same with a space before it, so a cut at the last space within the first
  -- 160 characters (which gives 'x') fails here.
  if private.excerpt('x ' || repeat('a', 158) || ' b', 160) is distinct from 'x ' || repeat('a', 158) then
    raise exception 'excerpt: a word ending at the limit after a space must be kept';
  end if;

  -- No space: exactly 160 characters.
  if char_length(private.excerpt(repeat('x', 300), 160)) is distinct from 160 then
    raise exception 'excerpt: no-space source must give 160 characters';
  end if;

  -- Multi-byte: counted in code points, never in bytes, so no code point is
  -- split; a multi-code-point grapheme still can be (see the flags below).
  v_out := private.excerpt(repeat('🪨é', 150), 160);
  if char_length(v_out) is distinct from 160 or v_out is distinct from left(repeat('🪨é', 150), 160) then
    raise exception 'excerpt: multi-byte source gave % characters', char_length(v_out);
  end if;

  -- Counted in code points: 100 two-code-point flags (200 code points, no space)
  -- give exactly 160 code points.
  v_out := private.excerpt(v_flags, 160);
  if char_length(v_out) is distinct from 160 or v_out is distinct from left(v_flags, 160) then
    raise exception 'excerpt: flag source gave % code points', char_length(v_out);
  end if;

  if private.excerpt(E'  a\n\nb  ', 160) is distinct from 'a b' then
    raise exception 'excerpt: whitespace must collapse and trim';
  end if;
  -- All six ASCII whitespace characters collapse and trim; the letter v is not one.
  if private.excerpt(E'\x0B\r\fa\x0B\r\f\tv\n\x0B', 160) is distinct from 'a v' then
    raise exception 'excerpt: every ASCII whitespace must collapse and trim, and only those';
  end if;

  -- A no-break space is an ordinary character: kept, never collapsed or trimmed.
  if private.excerpt('a' || chr(160) || 'b', 160) is distinct from 'a' || chr(160) || 'b' then
    raise exception 'excerpt: a no-break space must be kept as is';
  end if;
  if private.excerpt(chr(160), 160) is null then
    raise exception 'excerpt: a lone no-break space is not blank';
  end if;
end;
$$;
