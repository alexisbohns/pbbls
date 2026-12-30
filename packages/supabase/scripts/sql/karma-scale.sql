-- The Karma scale (#1944), checked as the owner of the database.
-- Spec: docs/superpowers/specs/2026-12-29-karma-scale-design.md
--
-- What verify-karma.ts cannot stage: a client can never write the ledger, so an
-- old pebble or an unpaid milestone only exists here. Runs in CI on the local
-- stack (job `schema`), never on the linked project. Rolls everything back; a
-- wrong value raises, and ON_ERROR_STOP turns that into a red step.
\set ON_ERROR_STOP 1
begin;

create function pg_temp.expect(label text, got anyelement, want anyelement) returns void language plpgsql as $$
begin
  if got is distinct from want then
    raise exception '%: got %, expected %', label, got, want;
  end if;
  raise notice 'ok  %', label;
end $$;

create function pg_temp.sign_in(p_user uuid) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claim.sub', p_user::text, true);
  perform set_config('request.jwt.claims', jsonb_build_object('sub', p_user, 'role', 'authenticated')::text, true);
end $$;

create function pg_temp.new_user() returns uuid language plpgsql as $$
declare v uuid := gen_random_uuid();
begin
  insert into auth.users (id, email) values (v, v || '@example.test');
  perform pg_temp.sign_in(v);
  return v;
end $$;

create function pg_temp.moment(p jsonb default '{}') returns uuid language sql as $$
  select public.save_moment(jsonb_build_object('name', 'm', 'happened_at', '2026-10-11T10:00:00Z') || p);
$$;

create function pg_temp.pebble(p_moment uuid, p jsonb default '{}') returns uuid language sql as $$
  select public.complete_pebble(jsonb_build_object(
    'moment_id', p_moment, 'intensity', 2, 'positiveness', 1,
    'emotion_ids', jsonb_build_array((select id from public.emotions order by slug limit 1)),
    'domain_ids', jsonb_build_array((select id from public.domains order by slug limit 1))) || p);
$$;

create function pg_temp.voice() returns jsonb language sql as $$
  select jsonb_build_object('voice', jsonb_build_object('id', v, 'duration_ms', 5000,
           'storage_path', auth.uid() || '/' || v || '/voice.m4a'))
    from (select gen_random_uuid() v) x;
$$;

create function pg_temp.earned(p_pebble uuid) returns int language sql as $$
  select coalesce(sum(delta), 0)::int from public.karma_events where ref_id = p_pebble;
$$;

create function pg_temp.events(p_pebble uuid) returns text language sql as $$
  select coalesce(string_agg(reason || ':' || delta, ',' order by reason, delta), '')
    from public.karma_events where ref_id = p_pebble;
$$;

-- A pebble as an older scale left it: p_total in one pebble_created event.
create function pg_temp.old_pebble(p_moment uuid, p_total int, p jsonb default '{}') returns uuid language plpgsql as $$
declare v uuid := pg_temp.pebble(p_moment, p);
begin
  delete from public.karma_events where ref_id = v;
  insert into public.karma_events (user_id, delta, reason, ref_id) values (auth.uid(), p_total, 'pebble_created', v);
  return v;
end $$;

-- 1. What a pebble earns --------------------------------------------------------
do $$
declare
  u uuid := pg_temp.new_user();
  soul uuid;
  m uuid;
  p uuid;
begin
  perform pg_temp.expect('a bare pebble', pg_temp.events(pg_temp.pebble(pg_temp.moment())), 'pebble_created:4');
  insert into public.souls (user_id, name) values (u, 'Mara') returning id into soul;
  m := pg_temp.moment(jsonb_build_object('snaps', jsonb_build_array(jsonb_build_object('storage_path', u || '/x'))));
  p := pg_temp.pebble(m, jsonb_build_object(
    'soul_ids', jsonb_build_array(soul),
    'domain_ids', (select jsonb_agg(id) from (select id from public.domains order by slug limit 2) d),
    'emotion_ids', (select jsonb_agg(id) from (select id from public.emotions order by slug limit 2) e),
    'cards', jsonb_build_array(jsonb_build_object('species_id', (select id from public.card_types limit 1), 'value', 'v'))));
  perform pg_temp.expect('a person, a photo, two domains, two emotions and a card add nothing', pg_temp.earned(p), 4);
  perform pg_temp.expect('told by a text', pg_temp.earned(pg_temp.pebble(pg_temp.moment('{"description":"a walk"}'))), 5);
  perform pg_temp.expect('told by a voice note', pg_temp.earned(pg_temp.pebble(pg_temp.moment(pg_temp.voice()))), 5);
  perform pg_temp.expect('told by both', pg_temp.earned(pg_temp.pebble(pg_temp.moment(pg_temp.voice() || '{"description":"a walk"}'))), 5);
  perform pg_temp.expect('blanks are not a text', pg_temp.earned(pg_temp.pebble(pg_temp.moment('{"description":"  \n "}'))), 4);
end $$;

-- 2. Told later, untold, told again ----------------------------------------------
do $$
declare
  u uuid := pg_temp.new_user();
  m uuid := pg_temp.moment();
  p uuid;
begin
  perform pg_temp.moment(jsonb_build_object('id', m, 'description', 'before'));
  perform pg_temp.moment(jsonb_build_object('id', m, 'description', ''));
  perform pg_temp.expect('a moment without a pebble earns nothing',
    (select count(*)::int from public.karma_events where user_id = u), 0);

  p := pg_temp.pebble(m);
  perform pg_temp.moment(jsonb_build_object('id', m, 'description', 'later'));
  perform pg_temp.expect('a text added later', pg_temp.events(p), 'pebble_created:4,pebble_enriched:1');
  perform pg_temp.moment(jsonb_build_object('id', m, 'description', ''));
  perform pg_temp.pebble(m);
  perform pg_temp.expect('removing the text takes nothing back', pg_temp.earned(p), 5);
  perform pg_temp.moment(jsonb_build_object('id', m, 'description', 'again'));
  perform pg_temp.moment(pg_temp.voice() || jsonb_build_object('id', m));
  perform pg_temp.expect('told again, twice over: no second point', pg_temp.events(p), 'pebble_created:4,pebble_enriched:1');
  perform public.delete_pebble(p);
  perform pg_temp.expect('deleting the pebble takes back all it earned', pg_temp.earned(p), 0);

  m := pg_temp.moment();
  p := pg_temp.pebble(m);
  perform pg_temp.moment(pg_temp.voice() || jsonb_build_object('id', m));
  perform pg_temp.expect('a voice note added later', pg_temp.events(p), 'pebble_created:4,pebble_enriched:1');
  perform pg_temp.moment(jsonb_build_object('id', m, 'remove_voice', true));
  perform pg_temp.expect('removing the voice note takes nothing back', pg_temp.earned(p), 5);
end $$;

-- 3. Pebbles from an older scale --------------------------------------------------
do $$
declare
  u uuid := pg_temp.new_user();
  m uuid := pg_temp.moment();
  p uuid := pg_temp.old_pebble(m, 9);
begin
  perform pg_temp.pebble(m, '{"intensity":3}');
  perform public.set_moment_souls(m, '{}');
  perform pg_temp.moment(jsonb_build_object('id', m, 'name', 'renamed', 'description', 'told'));
  perform pg_temp.expect('a pebble that earned more keeps it', pg_temp.events(p), 'pebble_created:9');

  m := pg_temp.moment('{"description":"told"}');
  p := pg_temp.old_pebble(m, 2);
  perform public.set_moment_souls(m, '{}');
  perform pg_temp.expect('an old told pebble is brought up by set_moment_souls', pg_temp.events(p), 'pebble_created:2,pebble_enriched:3');

  m := pg_temp.moment();
  p := pg_temp.old_pebble(m, 2);
  perform pg_temp.pebble(m, '{"intensity":3}');
  perform pg_temp.expect('an old bare pebble is brought up by complete_pebble', pg_temp.events(p), 'pebble_created:2,pebble_enriched:2');
end $$;

-- 4. The catalogue ------------------------------------------------------------------
do $$
begin
  perform pg_temp.expect('pebble milestones',
    (select string_agg(threshold || ':' || karma_reward, ' ' order by threshold)
       from public.achievements where family = 'pebble_count' and threshold <= 1500),
    '1:0 10:10 25:15 50:25 100:50 250:75 500:100 1000:150 1500:150');
  perform pg_temp.expect('every pebble milestone from 1,000 up pays 150',
    (select string_agg(distinct karma_reward::text, ' ') || ' x' || count(*)
       from public.achievements where family = 'pebble_count' and threshold >= 1000), '150 x19');
  perform pg_temp.expect('glyphs drawn',
    (select string_agg(threshold || ':' || karma_reward, ' ' order by threshold)
       from public.achievements where family = 'glyph_count'), '10:10 25:15 50:25 75:25 100:25');
  perform pg_temp.expect('glyphs sold',
    (select string_agg(threshold || ':' || karma_reward, ' ' order by threshold)
       from public.achievements where family = 'glyph_sales'), '1:10 5:15 10:25 25:25 50:25');
  perform pg_temp.expect('the blue pebble',
    (select karma_reward::int from public.achievements where slug = 'blue-pebble'), 25);
  perform pg_temp.expect('single firsts pay nothing',
    (select sum(karma_reward)::int from public.achievements
      where family in ('emotion_first','domain_first','first_stone','first_moment','first_pebble','first_collection','first_soul','first_glyph')), 0);
  perform pg_temp.expect('every emotion and every domain stay off',
    (select count(*)::int from public.achievements where slug in ('complete-emotions','complete-domains') and is_active), 0);
end $$;

-- 5. Milestones already reached, paid once ------------------------------------------
do $$
declare
  u uuid := pg_temp.new_user();
  w int;
begin
  insert into public.achievement_unlocks (user_id, achievement_id)
  select u, id from public.achievements
   where slug in ('pebble-count-10','pebble-count-25','blue-pebble','first-soul','glyph-count-10');
  insert into public.karma_events (user_id, delta, reason, ref_id)
  select u, karma_reward, 'grant', id from public.achievements where slug = 'glyph-count-10';
  select balance into w from public.wallet_balances where user_id = u;

  perform pg_temp.expect('three milestones were owed', private.pay_past_milestones(), 3);
  perform pg_temp.expect('10 + 15 + 25 reach the wallet',
    (select balance from public.wallet_balances where user_id = u) - w, 50);
  perform pg_temp.expect('they are grants',
    (select count(*)::int from public.karma_events where user_id = u and reason = 'grant' and type = 'credit'), 4);
  perform pg_temp.expect('a second run pays nothing', private.pay_past_milestones(), 0);
end $$;

-- 6. A milestone reached from now on -------------------------------------------------
do $$
declare
  u uuid := pg_temp.new_user();
  got int;
begin
  for i in 1..10 loop perform pg_temp.pebble(pg_temp.moment()); end loop;
  select karma_granted into got from public.check_achievements() where slug = 'pebble-count-10';
  perform pg_temp.expect('the tenth pebble pays 10', got, 10);
  perform public.check_achievements();
  perform pg_temp.expect('and is not owed again', private.pay_past_milestones(), 0);
  perform pg_temp.expect('ten bare pebbles and their milestone',
    (select balance from public.wallet_balances where user_id = u), 50);
end $$;

-- 7. The guide -------------------------------------------------------------------------
do $$
begin
  perform pg_temp.expect('the karma guide speaks both languages and promises no book',
    (select body_md_en not ilike '%book%' and body_md_fr is not null and body_md_fr not ilike '%livre%'
       from public.guides where slug = 'karma'), true);
end $$;

rollback;
