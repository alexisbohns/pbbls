-- Voice notes (#1727), part 4: housekeeping. Orphan lister, account purge.
--
-- 1. public.list_orphan_voice_files: the voice twin of list_orphan_snap_files.
--    Lists pebbles-voice objects no voice_notes row names, older than the grace
--    period, for the sweep-orphan-snaps edge function to remove through the
--    Storage API (a SQL delete on storage.objects is refused by Supabase).
-- 2. purge_account re-emitted with the voice_notes delete.
--
-- Standing-rule check (purge_account re-emission): body copied verbatim from
-- 20261030090300_achievements_purge_admin.sql (the latest emission of the
-- function), plus voice_notes: one delete and one v_counts entry beside the
-- snaps delete, nothing else changed. The >>> APPEND new per-user tables
-- marker is kept, and every delete of the base body is kept. No other pending
-- migration in this batch re-emits purge_account, so there is no union to
-- do. Grants are restated below (create or replace keeps them; stated so the
-- lockdown is visible beside the body). verify-account-purge.ts gains the
-- voice_notes seed and its zero-row assertion in the same change. No emotion
-- or domain is inserted, so sync_achievement_catalog() does not apply.

-- ---------------------------------------------------------------------------
-- 1. list_orphan_voice_files. Same shape as list_orphan_snap_files
-- (20261012090300:952), against the pebbles-voice bucket: objects live at
-- {user_id}/{voice_id}/voice.m4a, and are protected by a voice_notes row that
-- names them by id (segment 2) or by storage_path. The age guard covers
-- uploads whose save_moment has not landed yet.
-- Grants: service_role only.
-- ---------------------------------------------------------------------------
create or replace function public.list_orphan_voice_files(
  p_min_age_seconds integer default 86400,
  p_owner uuid default null
)
returns table(name text, size bigint, created_at timestamptz)
language sql
stable
security definer
set search_path = ''
as $$
  -- `materialized` so the UUID filter is applied before anything casts the
  -- segment: an inlined CTE would let the planner evaluate `::uuid` on a row
  -- the regex was meant to exclude.
  with candidates as materialized (
    select
      o.name,
      coalesce((o.metadata->>'size')::bigint, 0) as size,
      o.created_at,
      lower((storage.foldername(o.name))[2]) as voice_id
    from storage.objects o
    where o.bucket_id = 'pebbles-voice'
      and array_length(storage.foldername(o.name), 1) >= 2
      and (storage.foldername(o.name))[2]
          ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
      and o.created_at < now() - make_interval(secs => greatest(coalesce(p_min_age_seconds, 86400), 0))
      and (p_owner is null or (storage.foldername(o.name))[1] = p_owner::text)
  )
  select c.name, c.size, c.created_at
  from candidates c
  where not exists (
      select 1 from public.voice_notes vn where vn.id = c.voice_id::uuid
    )
    and not exists (
      select 1 from public.voice_notes vn where vn.storage_path = c.name
    )
  order by c.created_at, c.name;
$$;

revoke all on function public.list_orphan_voice_files(integer, uuid) from public, anon, authenticated;
grant execute on function public.list_orphan_voice_files(integer, uuid) to service_role;

-- ---------------------------------------------------------------------------
-- 2. purge_account. Base 20261030090300 (see the header).
-- ---------------------------------------------------------------------------
create or replace function public.purge_account(p_user_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_kept   uuid[];
  v_counts jsonb := '{}'::jsonb;
  v_n      bigint;
begin
  if p_user_id is null then
    raise exception 'missing_user_id' using errcode = '22004';
  end if;

  -- -------------------------------------------------------------------------
  -- (1) Marketplace rows the user OWNS. Own entitlements first:
  -- glyph_entitlements.karma_event_id references the buyer's own purchase
  -- karma_event with no cascade, so these must precede the karma_events
  -- delete in (3). Counterparties' entitlements reference their OWN events
  -- (buy_glyph links the entitlement to the buyer's spend) and are untouched.
  -- -------------------------------------------------------------------------
  delete from public.glyph_entitlements where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyph_entitlements', v_n);

  delete from public.glyph_favourites where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyph_favourites', v_n);

  -- -------------------------------------------------------------------------
  -- (2) Glyphs: anonymize the externally-referenced ones, delete the rest.
  -- Externally referenced = another user's entitlement (sold) ∪ another
  -- user's soul (RESTRICT FK) ∪ another user's collection (NO ACTION FK;
  -- a pebble's glyph is derived from its collections since 20261012090000)
  -- ∪ another user's profile glyph (SET NULL, kept for their UX) ∪ a domain
  -- default (NO ACTION FK).
  -- -------------------------------------------------------------------------
  select coalesce(array_agg(g.id), '{}') into v_kept
  from public.glyphs g
  where g.user_id = p_user_id
    and (
         exists (select 1 from public.glyph_entitlements e
                 where e.glyph_id = g.id and e.user_id <> p_user_id)
      or exists (select 1 from public.souls s
                 where s.glyph_id = g.id and s.user_id <> p_user_id)
      or exists (select 1 from public.collections c
                 where c.glyph_id = g.id and c.user_id <> p_user_id)
      or exists (select 1 from public.profiles pr
                 where pr.glyph_id = g.id and pr.user_id <> p_user_id)
      or exists (select 1 from public.domains d
                 where d.default_glyph_id = g.id)
    );

  update public.glyphs set user_id = null where id = any(v_kept);
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyphs_anonymized', v_n);

  -- Kept glyphs leave the market but keep the approved audit trail. Must run
  -- BEFORE the submitter detach below (this filters on submitter_id).
  update public.glyph_submissions
     set listed = false
   where glyph_id = any(v_kept) and submitter_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyph_submissions_delisted', v_n);

  -- Detach the user from every surviving submission: as submitter (kept
  -- glyphs above, plus glyphs admin_attribute_glyph moved to a new owner —
  -- those stay listed for that owner) and as reviewer (admin self-deletion).
  update public.glyph_submissions set submitter_id = null
   where submitter_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyph_submissions_detached', v_n);

  update public.glyph_submissions set reviewed_by = null
   where reviewed_by = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyph_submissions_unreviewed', v_n);

  -- -------------------------------------------------------------------------
  -- (3) Content, FK-ordered. Moments first: deleting a moment cascades its
  -- pebbles (pebbles.moment_id CASCADE) and snaps (snaps.moment_id CASCADE),
  -- and each pebble cascades pebble_cards / pebble_domains / pebble_souls /
  -- collection_pebbles. The pebbles delete then takes this user's pebbles on
  -- OTHER users' moments (participants, later); the snaps delete is
  -- belt-and-braces. So counts.moments is the user's moments, while
  -- counts.pebbles / counts.snaps count only rows NOT cascaded by that delete
  -- and read 0 until participants ship; the harness pins moments = <seeded>
  -- and pebbles = snaps = 0, and proves deletion with the zero-row table
  -- checks. Souls before glyphs (souls.glyph_id RESTRICT); collections before
  -- glyphs (collections.glyph_id NO ACTION).
  -- -------------------------------------------------------------------------
  delete from public.moments where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('moments', v_n);

  delete from public.pebbles where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('pebbles', v_n);

  delete from public.snaps where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('snaps', v_n);

  -- voice_notes (#1727): cascades from moments like snaps, so this reads 0 in
  -- the normal case; explicit for the same belt-and-braces reason. The files
  -- in pebbles-voice are removed by delete-account's storage walk.
  delete from public.voice_notes where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('voice_notes', v_n);

  delete from public.souls where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('souls', v_n);

  delete from public.collections where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('collections', v_n);

  delete from public.profiles where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('profiles', v_n);

  -- Anonymized glyphs now have user_id = null, so delete-by-owner removes
  -- exactly the non-kept remainder. Cascades take their submissions and any
  -- other users' favourites on them. No entitlement can reference a deleted
  -- glyph: any glyph with a foreign entitlement is in v_kept by construction.
  delete from public.glyphs where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('glyphs_deleted', v_n);

  -- Ledger: nothing references these rows any more — own entitlements went in
  -- (1); other users' entitlements point at their own events. The wallet and
  -- bounce triggers are AFTER INSERT only (20260629193636, 20260501000004),
  -- so this fires nothing.
  delete from public.karma_events where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('karma_events', v_n);

  -- -------------------------------------------------------------------------
  -- (4) auth.users-CASCADE rows. deleteUser would reap these, but deleting
  -- them here makes "all personal rows gone" true at RPC success and keeps
  -- re-runs meaningful when deleteUser is the step that failed.
  -- >>> APPEND new per-user tables from later milestones HERE. <<<
  -- -------------------------------------------------------------------------

  delete from public.achievement_views where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('achievement_views', v_n);

  delete from public.achievement_completions where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('achievement_completions', v_n);

  -- Detach, don't delete (#831): the moderation trail outlives the reporter.
  -- reporter_id carries `on delete set null`, so deleteUser would eventually
  -- do this too — the explicit statement exists for this section's stated
  -- reason: it makes "all personal rows gone" true at RPC success, and keeps a
  -- re-run meaningful when deleteUser was the step that failed.
  update public.content_reports set reporter_id = null where reporter_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('content_reports_detached', v_n);

  -- Reports AGAINST the departing user go: their content is gone with the
  -- account, so an open report about it is unresolvable. Must follow the
  -- detach above.
  delete from public.content_reports where target_user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('content_reports', v_n);

  -- The Art. 9 consent ledger (#775). Erasure wins over the Art. 7(1) duty to
  -- demonstrate consent: once there is no data subject, there is nothing left
  -- to demonstrate about. Controller decision, 2026-09-11, recorded as Q5 in
  -- docs/compliance/dpia.md.
  --
  -- Unlike its neighbours in this section, user_consents has NO on-delete
  -- cascade (it matches profiles, so the purge stays explicit). That makes this
  -- delete load-bearing rather than belt-and-braces: without it,
  -- auth.admin.deleteUser fails with 23503 and the account is left half-purged.
  delete from public.user_consents where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('user_consents', v_n);
  -- connections and connection_blocks are TWO-SIDED — deliberately NOT the
  -- usual user_id = p_user_id shape. Do not "simplify" them to a single
  -- column: that would silently halve the purge (D10). Deleting A removes the
  -- shared connection row (B just stops seeing it) and blocks in BOTH
  -- directions involving A (a block against a nonexistent user is
  -- meaningless).
  delete from public.connections where p_user_id in (user_a, user_b);
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('connections', v_n);

  delete from public.connection_invites where inviter_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('connection_invites', v_n);

  delete from public.connection_blocks where p_user_id in (blocker_id, blocked_id);
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('connection_blocks', v_n);

  delete from public.achievement_unlocks where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('achievement_unlocks', v_n);

  -- Unfolded monthly wraps (#1254). Cascades from auth.users; explicit for the
  -- same reason as its neighbours.
  delete from public.wrap_reveals where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('wrap_reveals', v_n);

  delete from public.log_reactions where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('log_reactions', v_n);

  delete from public.wallet_balances where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('wallet_balances', v_n);

  delete from public.bounces where user_id = p_user_id;
  get diagnostics v_n = row_count;
  v_counts := v_counts || jsonb_build_object('bounces', v_n);

  return jsonb_build_object(
    'user_id', p_user_id,
    'kept_glyphs', coalesce(array_length(v_kept, 1), 0),
    'counts', v_counts
  );
end;
$$;

revoke execute on function public.purge_account(uuid) from public, anon, authenticated;
grant  execute on function public.purge_account(uuid) to service_role;
