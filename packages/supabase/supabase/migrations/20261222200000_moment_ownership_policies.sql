-- Pebbles and snaps are written on the writer's own moments.
--
-- voice_notes has carried this rule since 20261208000346: the row's user_id is
-- the caller AND the moment belongs to the caller. pebbles and snaps predate
-- the moments split (20261012090000) and only had the first half. The RPCs
-- (save_moment, complete_pebble) already check the moment, so no client changes.
--
-- When participants land, they widen private.owns_moment's callers on purpose;
-- until then a moment has exactly one writer.

-- ---------------------------------------------------------------------------
-- 1. The ownership probe.
-- ---------------------------------------------------------------------------
-- Definer, like private.moment_is_hidden and for the same reason: an inline
-- subquery on moments inside a pebbles policy recurses (moments_select reads
-- pebbles). It answers about the caller only, and `private` is not served by
-- PostgREST.
create or replace function private.owns_moment(p_moment_id uuid)
returns boolean
language sql
security definer
stable
set search_path = ''
as $$
  select exists (
    select 1 from public.moments m
     where m.id = p_moment_id and m.user_id = (select auth.uid())
  );
$$;
revoke all on function private.owns_moment(uuid) from public, anon;
grant execute on function private.owns_moment(uuid) to authenticated;

-- ---------------------------------------------------------------------------
-- 2. Write policies.
-- ---------------------------------------------------------------------------
drop policy "pebbles_insert" on public.pebbles;
create policy "pebbles_insert" on public.pebbles
  for insert to authenticated
  with check (user_id = (select auth.uid()) and private.owns_moment(moment_id));

drop policy "pebbles_update" on public.pebbles;
create policy "pebbles_update" on public.pebbles
  for update to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()) and private.owns_moment(moment_id));

drop policy "snaps_insert" on public.snaps;
create policy "snaps_insert" on public.snaps
  for insert to authenticated
  with check (user_id = (select auth.uid()) and private.owns_moment(moment_id));

drop policy "snaps_update" on public.snaps;
create policy "snaps_update" on public.snaps
  for update to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()) and private.owns_moment(moment_id));

-- ---------------------------------------------------------------------------
-- 3. Readers: a moment is opened by its owner's pebble only.
-- ---------------------------------------------------------------------------
-- moments_select: verbatim from 20261012090000 but for one line, `p.user_id =
-- moments.user_id` in place of `p.user_id <> auth.uid()`. The first arm already
-- answers for the owner, so the old line is implied.
drop policy "moments_select" on public.moments;
create policy "moments_select" on public.moments
  for select to authenticated using (
    user_id = auth.uid()
    or (
      hidden_at is null
      -- Deliberate defence in depth: pebbles_select already applies to this subquery.
      and exists (
        select 1 from public.pebbles p
         where p.moment_id = moments.id
           and p.user_id = moments.user_id
           and (
             p.visibility = 'public'
             or (
               p.visibility = 'private'
               and exists (
                 select 1 from public.connections c
                  where c.user_a = least(auth.uid(), p.user_id)
                    and c.user_b = greatest(auth.uid(), p.user_id)
               )
             )
           )
           and not private.is_blocked_with(p.user_id)
      )
    )
  );

-- get_shared_pebble: verbatim from 20261012090200 but for the join, which now
-- also matches the owner. `create or replace` keeps the anon + authenticated grant.
create or replace function public.get_shared_pebble(p_pebble_id uuid)
returns jsonb
language sql
security definer
stable
set search_path = public
as $$
  select jsonb_build_object(
    'id', p.id,
    'name', m.name,
    'description', m.description,
    'happened_at', to_char(m.happened_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'),
    'intensity', p.intensity,
    'positiveness', p.positiveness,
    'render_svg', null::text,
    'glyph', private.resolve_pebble_glyph(p.id),
    'emotion', jsonb_build_object(
      'id', e.id, 'slug', e.slug, 'name', e.name, 'color', e.color,
      'primary_color', c.primary_color, 'secondary_color', c.secondary_color)
  )
  from public.pebbles p
  join public.moments m on m.id = p.moment_id and m.user_id = p.user_id
  join public.emotions e on e.id = p.emotion_id
  left join public.emotion_categories c on c.id = e.category_id
  where p.id = p_pebble_id
    and p.visibility = 'public'
    and m.hidden_at is null;
$$;
