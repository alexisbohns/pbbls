-- Voice notes (#1727), part 3: the owner-side readers return the note.
--
-- v_moments_full gains `voice` as its LAST column (create or replace can only
-- append): { id, storage_path, duration_ms } or null. The subquery runs under the
-- view's security_invoker, and voice_notes_select is owner-only, so a connection or
-- a stranger reading someone else's moment gets null, as `snaps` is empty there.
-- The `shared` column is never projected: no reader acts on it yet.
--
-- path_moments gains `has_voice` as its last column. A `returns table` change needs
-- drop + create; nothing in the database depends on the function (clients call it
-- by name over RPC), so the drop is safe. Grants and comment are re-stated.

-- v_moments_full: copied verbatim from 20261012090200_moments_split_readers.sql:70
-- (every existing column keeps its name, type and order); only `voice` is new.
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

-- path_moments: base 20261018120000_path_moments_souls.sql:5, plus has_voice.
drop function public.path_moments();
create function public.path_moments()
returns table (
  id uuid, name text, happened_at timestamptz, created_at timestamptz,
  first_snap_path text, pebble jsonb, has_voice boolean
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
        'emotion', case when e.id is null then null else jsonb_build_object('id', e.id, 'slug', e.slug, 'name', e.name) end,
        'glyph', public.resolve_pebble_glyph(p.id),
        'souls', coalesce((
          select jsonb_agg(jsonb_build_object('id', so.id, 'name', so.name, 'glyph_id', so.glyph_id) order by so.name)
          from public.pebble_souls ps join public.souls so on so.id = ps.soul_id
          where ps.pebble_id = p.id), '[]'::jsonb))
       from public.pebbles p left join public.emotions e on e.id = p.emotion_id
      where p.moment_id = m.id and p.user_id = (select auth.uid())) as pebble,
    exists (select 1 from public.voice_notes vn where vn.moment_id = m.id) as has_voice
  from public.moments m
  where m.user_id = (select auth.uid())
  order by m.happened_at desc;
$$;
revoke all on function public.path_moments() from public, anon;
grant execute on function public.path_moments() to authenticated;
comment on function public.path_moments() is
  'The caller''s timeline, newest happened_at first. A null pebble is an uncompleted moment; pebble.souls lists its souls ordered by name (#1121); has_voice is true when the moment carries a voice note (#1727).';
