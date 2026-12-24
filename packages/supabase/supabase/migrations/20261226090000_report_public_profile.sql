-- report_public_profile (#840): report the person behind a public page.
--
-- report_content's 'profile' branch takes the person's user_id, and
-- get_public_profile never returns one (standing rule: cross-user reads never
-- hand out a user_id), so the page at /u/<handle> had nothing to file with. As
-- report_person does for a connection or an invite, this takes the ROUTE the
-- reporter met the person by, the handle, and resolves the person here.
--
-- report_content is CALLED, never re-emitted: the reason list, the snapshot,
-- cannot_report_own and "one open report per person" stay in one place.
create function public.report_public_profile(
  p_handle text,
  p_reason text,
  p_detail text default null
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_person uuid;
begin
  if auth.uid() is null then
    raise exception 'not_authenticated' using errcode = '42501';
  end if;

  -- get_public_profile's gates, so a page the caller cannot open is not a way
  -- to learn that a handle exists: unknown, private, hidden and blocked (in
  -- either direction) all answer one not_found.
  select p.user_id into v_person
    from public.profiles p
   where p.handle = lower(trim(p_handle))
     and p.public_profile = true
     and p.hidden_at is null
     and not private.is_blocked_with(p.user_id);

  if v_person is null then
    raise exception 'not_found';
  end if;

  return public.report_content('profile', v_person, p_reason, p_detail);
end;
$$;

revoke all on function public.report_public_profile(text, text, text) from public, anon;
grant execute on function public.report_public_profile(text, text, text) to authenticated;
