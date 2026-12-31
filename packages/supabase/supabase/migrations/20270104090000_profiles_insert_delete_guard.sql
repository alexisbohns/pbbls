-- Migration: close the insert and delete paths around profiles_privileged_guard
--
-- `profiles_privileged_guard` (20260902090000, extended by 20260916100000) pins
-- the capability, consent and moderation columns on UPDATE. The row's owner
-- also held DELETE and INSERT (20260411000001), which the guard never saw.
--
-- Two locks, each enough by itself:
--
--   1. No client deletes a profile. The row goes with the account, through
--      purge_account (security definer, unaffected).
--   2. A client insert carries the defaults on every pinned column. The insert
--      stays open because the web app creates a missing row with it when
--      handle_new_user did not; that path sets none of these columns.
--
-- STANDING RULE: a new privileged column on profiles goes into BOTH functions,
-- into the update trigger's column list, and into PINNED in
-- scripts/verify-profiles-privileged-guard.ts, in the same change.

-- ---------------------------------------------------------------------------
-- 1. No client deletes a profile.
-- ---------------------------------------------------------------------------
drop policy "profiles_delete" on public.profiles;
revoke delete on public.profiles from anon, authenticated;

-- ---------------------------------------------------------------------------
-- 2. A client insert cannot set a pinned column.
--
-- security INVOKER on purpose: current_user must be the PostgREST role. The
-- definer paths (handle_new_user) and the service role are exempt, as in
-- enforce_profile_privileged_columns.
--
-- public_profile is here and not in the update guard: on update it has its own
-- recent sign-in check (20260927120000), which an insert would skip.
-- ---------------------------------------------------------------------------
create function public.enforce_profile_insert_defaults()
returns trigger
language plpgsql
set search_path = public
as $$
begin
  if current_user not in ('authenticated', 'anon') then
    return new;
  end if;

  if new.is_admin is distinct from false
     or new.max_media_per_pebble is distinct from 1
     or new.public_profile is distinct from false
     or new.terms_accepted_at is not null
     or new.privacy_accepted_at is not null
     or new.hidden_at is not null
     or new.hidden_by is not null then
    raise exception 'profiles_privileged_column'
      using hint = 'A client creates a profile with the defaults for is_admin, max_media_per_pebble, public_profile, the consent timestamps and the moderation columns.';
  end if;

  return new;
end;
$$;

revoke execute on function public.enforce_profile_insert_defaults() from public, anon, authenticated;

create trigger profiles_insert_guard
  before insert on public.profiles
  for each row execute function public.enforce_profile_insert_defaults();
