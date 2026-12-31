-- Who the admin analytics count, checked as the owner of the database.
--
-- An account's address and sign-in provider cannot be staged by a client, so
-- this only exists here. Runs in CI on the local stack (job `schema`), never on
-- the linked project. Rolls everything back; a wrong value raises, and
-- ON_ERROR_STOP turns that into a red step.
\set ON_ERROR_STOP 1
begin;

create function pg_temp.expect(label text, got anyelement, want anyelement) returns void language plpgsql as $$
begin
  if got is distinct from want then
    raise exception '%: got %, expected %', label, got, want;
  end if;
  raise notice 'ok  %', label;
end $$;

create function pg_temp.account(p_email text, p_provider text default 'email') returns uuid language plpgsql as $$
declare v uuid := gen_random_uuid();
begin
  insert into auth.users (id, email, created_at, raw_app_meta_data)
  values (v, p_email, now() - interval '10 days', jsonb_build_object('provider', p_provider));
  return v;
end $$;

-- One pebble by p_user, made p_after their sign-up.
create function pg_temp.pebble(p_user uuid, p_after interval) returns void language plpgsql as $$
declare v_moment uuid; v_pebble uuid;
begin
  perform set_config('request.jwt.claim.sub', p_user::text, true);
  perform set_config('request.jwt.claims', jsonb_build_object('sub', p_user, 'role', 'authenticated')::text, true);
  v_moment := public.save_moment(jsonb_build_object('name', 'm', 'happened_at', '2026-10-11T10:00:00Z'));
  v_pebble := public.complete_pebble(jsonb_build_object(
    'moment_id', v_moment, 'intensity', 2, 'positiveness', 1,
    'emotion_ids', jsonb_build_array((select id from public.emotions order by slug limit 1)),
    'domain_ids', jsonb_build_array((select id from public.domains order by slug limit 1))));
  update public.pebbles set created_at = now() - interval '10 days' + p_after where id = v_pebble;
end $$;

create function pg_temp.counts(p_user uuid) returns boolean language sql as $$
  select exists (select 1 from private.analytics_users where id = p_user);
$$;

-- 1. The rule on the address ---------------------------------------------------------
do $$
declare v text;
begin
  foreach v in array array[
    'a@example.test', 'a@example.com', 'a@mail.example.org', 'A@EXAMPLE.COM',
    'test@somewhere.fr', 'test2@somewhere.fr', 'ada.test@somewhere.fr', 'ada+test1@somewhere.fr',
    'review@pbbls.app', 'review-friend@pbbls.app'
  ] loop
    perform pg_temp.expect(v || ' is a test address', private.is_test_email(v), true);
  end loop;
  foreach v in array array[
    'ada@somewhere.fr', 'contest@somewhere.fr', 'testa@somewhere.fr', 'ada@test-labs.fr',
    'ada@myexample.com', 'review@somewhere.fr', 'ada@pbbls.app', ''
  ] loop
    perform pg_temp.expect(quote_literal(v) || ' is not', private.is_test_email(v), false);
  end loop;
  perform pg_temp.expect('an account without an address is not', private.is_test_email(null), false);
end $$;

-- 2. Robots, people, and the figures ---------------------------------------------------
do $$
declare
  users_before int := (select total_users from public.v_analytics_kpi_daily where bucket_date = current_date);
  pebbles_before int := (select coalesce(sum(pebbles), 0) from public.v_analytics_pebble_volume_daily);
  robot uuid := pg_temp.account('adalovelace.12345@gmail.com', 'google');
  empty_robot uuid := pg_temp.account('gracehopper.54321@gmail.com', 'google');
  neighbour uuid := pg_temp.account('marie.75011@gmail.com', 'google');
  by_mail uuid := pg_temp.account('paul.69001@gmail.com');
  tester uuid := pg_temp.account('someone@example.test');
  no_address uuid := pg_temp.account(null, 'apple');
begin
  perform pg_temp.pebble(robot, interval '12 minutes');
  perform pg_temp.pebble(tester, interval '5 days');
  perform pg_temp.pebble(neighbour, interval '1 hour');
  perform pg_temp.expect('one short visit reads as a robot', pg_temp.counts(neighbour), false);
  perform pg_temp.pebble(neighbour, interval '3 days');

  perform pg_temp.expect('a robot does not count', pg_temp.counts(robot), false);
  perform pg_temp.expect('nor one that recorded nothing', pg_temp.counts(empty_robot), false);
  perform pg_temp.expect('a person with such an address counts once they come back', pg_temp.counts(neighbour), true);
  perform pg_temp.expect('nobody signing in by mail is a robot', pg_temp.counts(by_mail), true);
  perform pg_temp.expect('a test account does not count, however long it lasts', pg_temp.counts(tester), false);
  perform pg_temp.expect('an account without an address counts', pg_temp.counts(no_address), true);

  perform pg_temp.expect('the users figure grows by the three people',
    (select total_users from public.v_analytics_kpi_daily where bucket_date = current_date) - users_before, 3);
  perform pg_temp.expect('the pebbles figure grows by the two of the person',
    (select coalesce(sum(pebbles), 0) from public.v_analytics_pebble_volume_daily)::int - pebbles_before, 2);
end $$;

-- 3. No analytics view reads the raw tables ----------------------------------------------
-- A view added or re-emitted later must read the two filtered ones as well.
select pg_temp.expect('no analytics view reads auth.users or public.pebbles',
  (select string_agg(distinct v.relname, ', ')
     from pg_class v
     join pg_rewrite r on r.ev_class = v.oid
     join pg_depend d on d.objid = r.oid and d.classid = 'pg_rewrite'::regclass and d.refclassid = 'pg_class'::regclass
    where v.relnamespace = 'public'::regnamespace
      and v.relname like 'v\_analytics\_%'
      and d.refobjid in ('auth.users'::regclass, 'public.pebbles'::regclass)), null::text);

-- 4. Closed to clients ---------------------------------------------------------------------
select pg_temp.expect(r || ' cannot read ' || v, has_table_privilege(r, v, 'select'), false)
  from unnest(array['anon', 'authenticated']) r,
       unnest(array['private.analytics_users', 'private.analytics_pebbles']) v;

rollback;
