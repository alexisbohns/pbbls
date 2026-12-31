-- The admin analytics count people, not machines and test accounts.
--
-- Google Play signs a robot in with a throwaway Google account to try each build
-- we upload, and our own harnesses and test runs leave accounts behind. All of
-- them counted as users, sign-ups and pebbles.
--
-- Three pieces:
--   1. private.is_test_email(text): the addresses that belong to nobody.
--   2. private.analytics_users and private.analytics_pebbles: the accounts and
--      the pebbles an analytics view may count.
--   3. every analytics view, re-emitted from its last definition, reading those
--      two instead of auth.users and public.pebbles. Nothing else changes in
--      them: same columns, same grants, so the get_* RPCs stay as they are,
--      save get_retention_cohorts, which reads the accounts itself.
--
-- Read-only: no account is deleted or marked. An account counts again as soon
-- as the rule stops matching it.

-- 1. The rule on the address -------------------------------------------------------

create function private.is_test_email(p_email text)
returns boolean
language sql
immutable
set search_path = ''
as $$
  select coalesce(
    -- Domains reserved for documentation and tests (RFC 2606): no mailbox exists.
    lower(p_email) ~ '@([^@]+\.)?example\.(com|net|org)$'
    or lower(p_email) ~ '[@.](test|example|invalid|localhost)$'
    -- "test" as a word of its own in the name: test, test2, ada.test. Never "contest".
    or lower(p_email) ~ '^([^@]*[^a-z@])?test([^a-z@][^@]*)?@'
    -- The store-review accounts (scripts/seed-review-account.ts).
    or lower(p_email) ~ '^review[^@]*@pbbls\.app$',
    false
  );
$$;

comment on function private.is_test_email(text) is
  'True for an address that belongs to no real person: reserved domains, "test" as a word, the store-review accounts.';

revoke all on function private.is_test_email(text) from public, anon, authenticated;

-- 2. Who counts ----------------------------------------------------------------------

-- A Play robot is a Google sign-in on `letters.12345@gmail.com` whose activity
-- stops within two days. The last condition protects a real person with such an
-- address: they count from the first pebble they make after that.
create view private.analytics_users as
select u.id, u.created_at
from auth.users u
where not private.is_test_email(u.email)
  and not (
    lower(coalesce(u.email, '')) ~ '^[a-z]+\.[0-9]{5}@gmail\.com$'
    and u.raw_app_meta_data ->> 'provider' = 'google'
    and not exists (
      select 1 from public.pebbles p
      where p.user_id = u.id
        and p.created_at > u.created_at + interval '2 days'
    )
  );

comment on view private.analytics_users is
  'The accounts the admin analytics count: neither a test account nor a Google Play robot. No address leaves this view.';

create view private.analytics_pebbles as
select p.id, p.user_id, p.moment_id, p.created_at, p.emotion_id, p.intensity
from public.pebbles p
join private.analytics_users u on u.id = p.user_id;

comment on view private.analytics_pebbles is
  'The pebbles of private.analytics_users: what an analytics view reads instead of public.pebbles.';

revoke all on private.analytics_users    from public, anon, authenticated;
revoke all on private.analytics_pebbles  from public, anon, authenticated;

-- 3. The analytics views, on those two -------------------------------------------------

create or replace view public.v_analytics_kpi_daily as
with days as (
  select generate_series(
    coalesce((select min(created_at)::date from private.analytics_pebbles), current_date),
    current_date,
    interval '1 day'
  )::date as bucket_date
),
totals as (
  select
    d.bucket_date,
    (select count(*) from private.analytics_users u where u.created_at::date <= d.bucket_date) as total_users
  from days d
),
day_counts as (
  select
    d.bucket_date,
    count(distinct p.user_id) filter (where p.created_at::date = d.bucket_date) as dau,
    count(*)                  filter (where p.created_at::date = d.bucket_date) as pebbles_today
  from days d
  left join private.analytics_pebbles p on p.created_at::date = d.bucket_date
  group by d.bucket_date
),
rolling as (
  select
    d.bucket_date,
    (select count(distinct p.user_id) from private.analytics_pebbles p
       where p.created_at::date >  d.bucket_date - 7
         and p.created_at::date <= d.bucket_date) as wau,
    (select count(distinct p.user_id) from private.analytics_pebbles p
       where p.created_at::date >  d.bucket_date - 30
         and p.created_at::date <= d.bucket_date) as mau
  from days d
)
select
  t.bucket_date,
  t.total_users::int           as total_users,
  d.dau::int                   as dau,
  d.pebbles_today::int         as pebbles_today,
  r.wau::int                   as wau,
  r.mau::int                   as mau,
  case when r.mau > 0 then round((d.dau::numeric / r.mau) * 100, 2) else null end as dau_mau_pct
from totals t
join day_counts d using (bucket_date)
join rolling r    using (bucket_date);

create or replace view public.v_analytics_retention_cohorts_weekly as
with users_with_cohort as (
  select
    u.id                                       as user_id,
    date_trunc('week', u.created_at)::date     as cohort_week
  from private.analytics_users u
),
cohort_size as (
  select cohort_week, count(*)::int as size
  from users_with_cohort
  group by cohort_week
),
-- Full (cohort_week × week_offset) grid: every cohort gets a row for every
-- week from 0 up to the current week, including cohorts with no pebbles.
grid as (
  select
    cs.cohort_week,
    cs.size                                                                 as cohort_size,
    gs::int                                                                 as week_offset
  from cohort_size cs
  cross join lateral generate_series(
    0,
    greatest(0, ((date_trunc('week', current_date)::date - cs.cohort_week) / 7)::int)
  ) as gs
),
activity as (
  select
    uc.cohort_week,
    ((date_trunc('week', p.created_at)::date - uc.cohort_week) / 7)::int    as week_offset,
    count(distinct p.user_id)::int                                          as active_users
  from users_with_cohort uc
  join private.analytics_pebbles p on p.user_id = uc.user_id
  where p.created_at >= uc.cohort_week
  group by uc.cohort_week, week_offset
)
select
  g.cohort_week,
  g.week_offset,
  g.cohort_size,
  -- W0 = 100% by definition: every cohort member is "active" in their signup week.
  case when g.week_offset = 0 then g.cohort_size
       else coalesce(a.active_users, 0)
  end                                                                       as active_users,
  case
    when g.cohort_size = 0 then 0::numeric
    when g.week_offset = 0 then 100::numeric
    else round((coalesce(a.active_users, 0)::numeric / g.cohort_size) * 100, 1)
  end                                                                       as retention_pct
from grid g
left join activity a using (cohort_week, week_offset);

create or replace view public.v_analytics_pebble_volume_daily as
with days as (
  select generate_series(
    coalesce((select min(created_at)::date from private.analytics_pebbles), current_date),
    current_date,
    interval '1 day'
  )::date as bucket_date
),
day_pebbles as (
  select
    p.created_at::date                                  as bucket_date,
    count(*)::int                                       as pebbles,
    count(*) filter (
      where exists (
        select 1 from public.snaps s where s.moment_id = p.moment_id
      )
    )::int                                              as pebbles_with_picture,
    count(*) filter (
      where exists (
        select 1 from public.collection_pebbles cp where cp.pebble_id = p.id
      )
    )::int                                              as pebbles_in_collection,
    count(*) filter (
      where exists (
        select 1 from public.collection_pebbles cp
        join public.collections c on c.id = cp.collection_id
        join public.glyphs g on g.id = c.glyph_id
        where cp.pebble_id = p.id and g.is_custom
      )
    )::int                                              as pebbles_with_custom_glyph,
    count(distinct p.user_id)::int                      as active_users
  from private.analytics_pebbles p
  group by p.created_at::date
)
select
  d.bucket_date,
  coalesce(dp.pebbles, 0)                   as pebbles,
  coalesce(dp.pebbles_with_picture, 0)      as pebbles_with_picture,
  coalesce(dp.pebbles_in_collection, 0)     as pebbles_in_collection,
  coalesce(dp.pebbles_with_custom_glyph, 0) as pebbles_with_custom_glyph,
  coalesce(dp.active_users, 0)              as active_users
from days d
left join day_pebbles dp using (bucket_date);

create or replace view public.v_analytics_pebble_enrichment_daily as
with base as (
  select
    p.created_at::date                                            as bucket_date,
    p.id,
    m.description,
    p.intensity,
    exists (select 1 from public.snaps s
              where s.moment_id = p.moment_id)                    as has_picture,
    exists (select 1 from public.collection_pebbles cp
              where cp.pebble_id = p.id)                          as in_collection,
    exists (select 1 from public.pebble_souls ps
              where ps.pebble_id = p.id)                          as has_soul,
    exists (select 1 from public.collection_pebbles cp
              join public.collections c on c.id = cp.collection_id
              join public.glyphs g on g.id = c.glyph_id
              where cp.pebble_id = p.id and g.is_custom)          as has_custom_glyph
  from private.analytics_pebbles p
  join public.moments m on m.id = p.moment_id
)
select
  bucket_date,
  count(*)::int                                                                  as total_pebbles,
  round(100.0 * count(*) filter (where has_picture)
                / nullif(count(*), 0), 1)                                        as pct_with_picture,
  round(100.0 * count(*) filter (where in_collection)
                / nullif(count(*), 0), 1)                                        as pct_in_collection,
  round(100.0 * count(*) filter (where has_custom_glyph)
                / nullif(count(*), 0), 1)                                        as pct_with_custom_glyph,
  round(100.0 * count(*) filter (where description is not null
                                   and length(description) > 0)
                / nullif(count(*), 0), 1)                                        as pct_with_thought,
  round(100.0 * count(*) filter (where has_soul)
                / nullif(count(*), 0), 1)                                        as pct_with_soul,
  round(100.0 * count(*) filter (where intensity is not null)
                / nullif(count(*), 0), 1)                                        as pct_with_intensity
from base
group by bucket_date;

create or replace view public.v_analytics_user_averages_weekly as
with weeks as (
  select date_trunc('week', d)::date as bucket_week
  from generate_series(
    coalesce(
      date_trunc('week', (select min(created_at) from private.analytics_pebbles))::date,
      date_trunc('week', current_date)::date
    ),
    date_trunc('week', current_date)::date,
    interval '1 week'
  ) as d
),
active as (
  select
    date_trunc('week', p.created_at)::date as bucket_week,
    p.user_id
  from private.analytics_pebbles p
  group by 1, 2
),
active_counts as (
  select bucket_week, count(*)::int as active_users
  from active
  group by bucket_week
),
glyph_counts as (
  select a.bucket_week, count(*)::int as glyph_count
  from active a
  join public.glyphs g
    on g.user_id = a.user_id
   and g.created_at < (a.bucket_week + interval '7 days')
  group by a.bucket_week
),
soul_counts as (
  select a.bucket_week, count(*)::int as soul_count
  from active a
  join public.souls s
    on s.user_id = a.user_id
   and s.created_at < (a.bucket_week + interval '7 days')
  group by a.bucket_week
),
collection_counts as (
  select a.bucket_week, count(*)::int as collection_count
  from active a
  join public.collections c
    on c.user_id = a.user_id
   and c.created_at < (a.bucket_week + interval '7 days')
  group by a.bucket_week
)
select
  w.bucket_week,
  coalesce(ac.active_users, 0) as active_users,
  case when coalesce(ac.active_users, 0) > 0
    then round(coalesce(gc.glyph_count, 0)::numeric / ac.active_users, 2)
    else 0::numeric
  end as avg_glyphs,
  case when coalesce(ac.active_users, 0) > 0
    then round(coalesce(sc.soul_count, 0)::numeric / ac.active_users, 2)
    else 0::numeric
  end as avg_souls,
  case when coalesce(ac.active_users, 0) > 0
    then round(coalesce(cc.collection_count, 0)::numeric / ac.active_users, 2)
    else 0::numeric
  end as avg_collections
from weeks w
left join active_counts     ac on ac.bucket_week = w.bucket_week
left join glyph_counts      gc on gc.bucket_week = w.bucket_week
left join soul_counts       sc on sc.bucket_week = w.bucket_week
left join collection_counts cc on cc.bucket_week = w.bucket_week;

create or replace view public.v_analytics_emotion_share_weekly as
with weekly_pebbles as (
  select
    date_trunc('week', p.created_at)::date as bucket_week,
    p.id,
    p.emotion_id
  from private.analytics_pebbles p
),
totals as (
  select bucket_week, count(*)::int as total_pebbles
  from weekly_pebbles
  group by bucket_week
)
select
  wp.bucket_week,
  e.id    as emotion_id,
  e.slug  as emotion_slug,
  e.name  as emotion_name,
  e.color,
  count(*)::int                                                  as pebbles_with_emotion,
  t.total_pebbles,
  round(100.0 * count(*) / nullif(t.total_pebbles, 0), 2)        as share_pct
from weekly_pebbles wp
join public.emotions e on e.id = wp.emotion_id
join totals t          on t.bucket_week = wp.bucket_week
group by wp.bucket_week, e.id, e.slug, e.name, e.color, t.total_pebbles;

create or replace view public.v_analytics_domain_share_weekly as
with weekly_pebbles as (
  select
    date_trunc('week', p.created_at)::date as bucket_week,
    p.id
  from private.analytics_pebbles p
),
totals as (
  select bucket_week, count(*)::int as total_pebbles
  from weekly_pebbles
  group by bucket_week
)
select
  wp.bucket_week,
  d.id                                                                       as domain_id,
  d.slug                                                                     as domain_slug,
  d.name                                                                     as domain_name,
  d.label                                                                    as domain_label,
  array_position(
    array['zoe','asphaleia','philia','time','eudaimonia']::text[],
    d.slug
  )                                                                          as domain_level,
  count(distinct wp.id)::int                                                 as pebbles_in_domain,
  t.total_pebbles,
  round(100.0 * count(distinct wp.id) / nullif(t.total_pebbles, 0), 2)       as share_pct
from weekly_pebbles wp
join public.pebble_domains pd on pd.pebble_id = wp.id
join public.domains d         on d.id = pd.domain_id
join totals t                 on t.bucket_week = wp.bucket_week
group by wp.bucket_week, d.id, d.slug, d.name, d.label, t.total_pebbles;

create or replace view public.v_analytics_bounce_distribution_today as
with all_buckets(bucket_order, bucket_label, lo, hi) as (
  values
    (0, '0',      0,    0),
    (1, '1-10',   1,    10),
    (2, '11-25',  11,   25),
    (3, '26-50',  26,   50),
    (4, '51-100', 51,   100),
    (5, '100+',   101,  2147483647)
),
scored as (
  -- Floor at 0 only for bucketing; the underlying score column may be negative.
  select greatest(b.score, 0) as score
  from public.bounces b
    join private.analytics_users au on au.id = b.user_id
),
binned as (
  select ab.bucket_order, ab.bucket_label,
         count(s.score)::int as users
  from all_buckets ab
  left join scored s on s.score between ab.lo and ab.hi
  group by ab.bucket_order, ab.bucket_label
),
median as (
  select percentile_cont(0.5) within group (order by score)::numeric as median_score
  from scored
),
maintaining as (
  -- A user "maintains" if their current score is >= the score they had 7 days
  -- ago. We reconstruct the 7-day-ago score from karma_events rather than
  -- relying on a snapshot history table (which doesn't exist yet).
  select
    case when count(*) = 0 then null
         else round(100.0 * count(*) filter (where curr >= prev) / count(*), 1)
    end as pct_maintaining
  from (
    select
      b.user_id,
      greatest(b.score, 0) as curr,
      greatest(coalesce((
        select sum(ke.delta)::int
        from public.karma_events ke
        where ke.user_id = b.user_id
          and ke.created_at < now() - interval '7 days'
      ), 0), 0) as prev
    from public.bounces b
    join private.analytics_users au on au.id = b.user_id
  ) x
),
mau as (
  -- MAU = users with >=1 pebble in the last 30 days.
  select distinct p.user_id
  from private.analytics_pebbles p
  where p.created_at >= now() - interval '30 days'
),
active_days as (
  -- For each MAU user, count distinct calendar days with >=1 pebble in the
  -- last 7 days. Average across MAU. Users with zero days in the window
  -- still count as 0 in the average so the metric reflects all MAU.
  select
    case when count(*) = 0 then null
         else round(avg(coalesce(d.days, 0))::numeric, 2)
    end as avg_active_days_per_week
  from mau m
  left join lateral (
    select count(distinct p.created_at::date) as days
    from private.analytics_pebbles p
    where p.user_id = m.user_id
      and p.created_at >= now() - interval '7 days'
  ) d on true
)
select
  current_date            as bucket_date,
  b.bucket_order,
  b.bucket_label,
  b.users,
  med.median_score,
  mt.pct_maintaining,
  ad.avg_active_days_per_week
from binned b
cross join median       med
cross join maintaining  mt
cross join active_days  ad;

create or replace view public.v_analytics_quality_signals_today as
with
  -- Pebbles per WAU: last 7 days vs the prior 7 days.
  pebbles_per_wau_current as (
    select round(
      count(*)::numeric / nullif(count(distinct p.user_id), 0)
    , 2) as v
    from private.analytics_pebbles p
    where p.created_at >= now() - interval '7 days'
  ),
  pebbles_per_wau_previous as (
    select round(
      count(*)::numeric / nullif(count(distinct p.user_id), 0)
    , 2) as v
    from private.analytics_pebbles p
    where p.created_at >= now() - interval '14 days'
      and p.created_at <  now() - interval '7 days'
  ),
  -- D1 retention: cohort signed up yesterday, active today.
  -- Previous period: cohort signed up two days ago, active yesterday.
  d1_current as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date = current_date
        where u.created_at::date = current_date - 1)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 1), 0)
    , 1) as v
  ),
  d1_previous as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date = current_date - 1
        where u.created_at::date = current_date - 2)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 2), 0)
    , 1) as v
  ),
  -- D7 retention: cohort signed up 7 days ago, active any day in days 1-7
  -- after signup. Previous period: cohort signed up 14 days ago.
  d7_current as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date between current_date - 6 and current_date
        where u.created_at::date = current_date - 7)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 7), 0)
    , 1) as v
  ),
  d7_previous as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date between current_date - 13 and current_date - 7
        where u.created_at::date = current_date - 14)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 14), 0)
    , 1) as v
  ),
  -- D30 retention: cohort signed up 30 days ago, active in days 1-30 after
  -- signup. Previous period: cohort signed up 60 days ago.
  d30_current as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date between current_date - 29 and current_date
        where u.created_at::date = current_date - 30)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 30), 0)
    , 1) as v
  ),
  d30_previous as (
    select round(100.0 *
      (select count(distinct u.id)
         from private.analytics_users u
         join private.analytics_pebbles p
           on p.user_id = u.id
          and p.created_at::date between current_date - 59 and current_date - 30
        where u.created_at::date = current_date - 60)::numeric
      / nullif((select count(*) from private.analytics_users u
                  where u.created_at::date = current_date - 60), 0)
    , 1) as v
  )
select
  current_date as bucket_date,
  t.indicator_order,
  t.indicator_key,
  t.indicator_label,
  t.unit,
  t.value,
  t.previous_value,
  t.available
from (values
  -- Order matches the spec / mockup. `available = false` marks indicators
  -- whose source data isn't captured yet (Phase B + C).
  (1, 'median_session_seconds',      'Median session duration',         'seconds',  null::numeric,                              null::numeric,                               false),
  (2, 'sessions_per_wau',            'Sessions per active user / week', 'sessions', null::numeric,                              null::numeric,                               false),
  (3, 'pebbles_per_wau',             'Pebbles per active user / week',  'pebbles',  (select v from pebbles_per_wau_current),    (select v from pebbles_per_wau_previous),    true),
  (4, 'pct_revisits_to_past_pebbles','% revisits to past pebbles',      'percent',  null::numeric,                              null::numeric,                               false),
  (5, 'd1_retention',                'D1 retention',                    'percent',  (select v from d1_current),                 (select v from d1_previous),                 true),
  (6, 'd7_retention',                'D7 retention',                    'percent',  (select v from d7_current),                 (select v from d7_previous),                 true),
  (7, 'd30_retention',               'D30 retention',                   'percent',  (select v from d30_current),                (select v from d30_previous),                true),
  (8, 'friction_events_per_session', 'Friction events / session',       'events',   null::numeric,                              null::numeric,                               false)
) as t(indicator_order, indicator_key, indicator_label, unit, value, previous_value, available);

-- Reads the sign-up weeks itself, so it needs the same accounts.
create or replace function public.get_retention_cohorts()
returns setof public.v_analytics_retention_cohorts_weekly
language plpgsql
security definer
set search_path = public, auth
as $$
begin
  if not public.is_admin(auth.uid()) then
    raise exception 'insufficient_privilege' using errcode = '42501';
  end if;

  return query
    with last_cohorts as (
      select date_trunc('week', u.created_at)::date as cohort_week
      from private.analytics_users u
      group by 1
      order by 1 desc
      limit 8
    )
    select v.*
    from public.v_analytics_retention_cohorts_weekly v
    join last_cohorts lc using (cohort_week);
end;
$$;
