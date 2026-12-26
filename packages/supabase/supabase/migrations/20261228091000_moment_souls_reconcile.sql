-- People on a moment: repair what the switch left behind (#1871).
-- Spec: docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md
--
-- A complete_pebble call that was already running its old body while
-- 20261228090000 was applied resumes once that commits, and writes people to
-- pebble_souls only. The moment then lacks them, or keeps people the call
-- removed. In those calls pebble_souls is the newer answer, so it wins here.
--
-- Changes nothing when the tables agree. A moment without its owner's pebble is
-- never touched: moment_souls is the only place its people are. A pebble_souls
-- row naming another user's soul is not copied, and not deleted either.
--
-- Standing-rule check: no function is re-emitted; no emotion or domain inserts.
do $$
begin
  -- Waits for the calls above to finish, and holds new ones until this commits.
  lock table public.pebble_souls in share row exclusive mode;

  delete from public.moment_souls ms
   using public.pebbles p, public.moments m
   where p.moment_id = ms.moment_id
     and m.id = p.moment_id and m.user_id = p.user_id
     and not exists (
       select 1 from public.pebble_souls ps
        where ps.pebble_id = p.id and ps.soul_id = ms.soul_id);

  insert into public.moment_souls (moment_id, soul_id)
  select p.moment_id, ps.soul_id
    from public.pebble_souls ps
    join public.pebbles p on p.id = ps.pebble_id
    join public.moments m on m.id = p.moment_id and m.user_id = p.user_id
    join public.souls   s on s.id = ps.soul_id  and s.user_id = p.user_id
  on conflict (moment_id, soul_id) do nothing;
end;
$$;
