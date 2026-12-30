-- Milestones pay (#1944).
-- Spec: docs/superpowers/specs/2026-12-29-karma-scale-design.md
--
-- check_achievements and claim_blue_pebble already pay karma_reward at unlock, so
-- only the amounts change. The admin can still edit each one.
--
-- Standing-rule check: no emotion or domain inserts; purge_account is not
-- re-emitted and karma_events is already in it.

-- ---------------------------------------------------------------------------
-- 1. The amounts.
-- ---------------------------------------------------------------------------
update public.achievements a
   set karma_reward = v.karma
  from (values
    ('pebble_count', 10, 10), ('pebble_count', 25, 15), ('pebble_count', 50, 25),
    ('pebble_count', 100, 50), ('pebble_count', 250, 75), ('pebble_count', 500, 100),
    ('glyph_count', 10, 10), ('glyph_count', 25, 15), ('glyph_count', 50, 25),
    ('glyph_count', 75, 25), ('glyph_count', 100, 25),
    ('glyph_sales', 1, 10), ('glyph_sales', 5, 15), ('glyph_sales', 10, 25),
    ('glyph_sales', 25, 25), ('glyph_sales', 50, 25)
  ) v(family, threshold, karma)
 where a.family = v.family and a.threshold = v.threshold;
-- 1,000 and every 500 after, up to the catalogue's last row (10,000).
update public.achievements set karma_reward = 150 where family = 'pebble_count' and threshold >= 1000;
update public.achievements set karma_reward = 25 where slug = 'blue-pebble';

-- ---------------------------------------------------------------------------
-- 2. Those already reached, paid once.
-- ---------------------------------------------------------------------------
-- A reward is read at unlock and never paid afterwards (decision 2026-07-30).
-- This is the one exception, for the day the scale goes live: never call it after
-- a later price change. A milestone already granted is skipped, so running it
-- twice pays nothing more. The lock holds check_achievements and
-- claim_blue_pebble out while it reads.
create function private.pay_past_milestones()
returns int
language plpgsql
set search_path = public
as $$
declare
  v_paid int;
begin
  lock table public.achievement_unlocks in share row exclusive mode;
  insert into public.karma_events (user_id, delta, reason, type, ref_id)
  select u.user_id, a.karma_reward, 'grant', 'credit', a.id
    from public.achievement_unlocks u
    join public.achievements a on a.id = u.achievement_id
   where a.is_active
     and a.karma_reward > 0
     and a.family in ('pebble_count', 'glyph_count', 'glyph_sales', 'first_five')
     and not exists (
       select 1 from public.karma_events ke
        where ke.user_id = u.user_id and ke.ref_id = a.id and ke.reason = 'grant');
  get diagnostics v_paid = row_count;
  return v_paid;
end;
$$;
revoke all on function private.pay_past_milestones() from public, anon, authenticated;
comment on function private.pay_past_milestones() is
  'One-time payment of the milestones reached before the karma scale (#1944). Safe to run twice; never for a later price change.';
select private.pay_past_milestones();

-- ---------------------------------------------------------------------------
-- 3. The guide.
-- ---------------------------------------------------------------------------
-- Only over the seeded text: a version edited in the admin is left alone.
update public.guides
   set body_md_en = 'Each pebble earns 4 karma, and 5 when you tell it, in writing or by voice. As your pebbles and glyphs add up, milestones earn you more. You can spend your karma on glyphs. Nobody else sees it.',
       body_md_fr = 'Chaque galet te rapporte 4 karma, et 5 quand tu le racontes, par écrit ou à la voix. Au fil de tes galets et de tes glyphes, des paliers t''en rapportent encore. Tu peux dépenser ton karma pour des glyphes. Personne d''autre ne le voit.'
 where slug = 'karma'
   and body_md_en = 'Karma grows as you record and complete moments and reach milestones. It is never shown to anyone else. Today it can be spent on glyphs; later it will count toward a printed book of your year.';
