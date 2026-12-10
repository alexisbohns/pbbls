-- Voice notes (#1727): the table and the private bucket.
--
-- A moment can hold one short recording of the author's own voice, a keepsake
-- of the same rank as a photo. It gets its own table (not a snaps row) so that
-- the duration and the later share switch have a home, and so a transcript or
-- more audio can arrive without touching photos.
--
-- Owner-only: the table's policies and the bucket's object policies admit the
-- author and nobody else. A connection can read neither the row nor the file,
-- whatever the pebble's visibility. All writes go through save_moment (a later
-- migration); the insert/update/delete policies exist for the same reason the
-- snaps ones do, as the owner's ceiling, not as a client write path.
--
-- `shared` is reserved for the sharing project. No writer sets it and no
-- reader acts on it in this work.
--
-- Standing-rule check: not a purge_account re-emission (purge is handled in
-- the voice_notes_housekeeping migration), and no emotion or domain is
-- inserted, so sync_achievement_catalog() does not apply.

-- ============================================================
-- Table
-- ============================================================

create table public.voice_notes (
  -- No default on purpose: the id is also the storage path segment, so the client supplies it.
  id uuid primary key,
  moment_id uuid not null unique references public.moments(id) on delete cascade,
  user_id uuid not null references auth.users(id),
  storage_path text not null,
  duration_ms integer not null check (duration_ms between 1000 and 60000),
  shared boolean not null default false,
  created_at timestamptz not null default now()
);

-- moment_id is indexed by its unique constraint. user_id needs its own index
-- for the owner-only policies and the account purge, as snaps_user_id would.
create index voice_notes_user_id_idx on public.voice_notes (user_id);

alter table public.voice_notes enable row level security;

create policy "voice_notes_select" on public.voice_notes
  for select using (user_id = (select auth.uid()));
-- insert and update also require owning the moment: with unique(moment_id), a
-- row planted on someone else's moment would block the owner's own voice note.
create policy "voice_notes_insert" on public.voice_notes
  for insert with check (
    user_id = (select auth.uid())
    and exists (select 1 from public.moments m where m.id = moment_id and m.user_id = (select auth.uid()))
  );
create policy "voice_notes_update" on public.voice_notes
  for update using (user_id = (select auth.uid()))
  with check (
    user_id = (select auth.uid())
    and exists (select 1 from public.moments m where m.id = moment_id and m.user_id = (select auth.uid()))
  );
create policy "voice_notes_delete" on public.voice_notes
  for delete using (user_id = (select auth.uid()));

-- ============================================================
-- Storage bucket
-- ============================================================
-- Private, `audio/mp4` only (AAC mono .m4a), 1 MB hard cap: a 60 s note is
-- expected under 400 KB. Files live at `{user_id}/{voice_id}/voice.m4a`.

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'pebbles-voice',
  'pebbles-voice',
  false,
  1048576,                          -- 1 MB hard cap
  array['audio/mp4']
)
on conflict (id) do update
  set public             = excluded.public,
      file_size_limit    = excluded.file_size_limit,
      allowed_mime_types = excluded.allowed_mime_types;

-- ============================================================
-- Owner-scoped object policies
-- ============================================================
-- The first folder segment must equal the caller's `auth.uid()`. No UPDATE
-- policy: replacing a file means delete + re-upload under a fresh voice id.

drop policy if exists "pebbles_voice_owner_select" on storage.objects;
create policy "pebbles_voice_owner_select" on storage.objects
  for select using (
    bucket_id = 'pebbles-voice'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

drop policy if exists "pebbles_voice_owner_insert" on storage.objects;
create policy "pebbles_voice_owner_insert" on storage.objects
  for insert with check (
    bucket_id = 'pebbles-voice'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

drop policy if exists "pebbles_voice_owner_delete" on storage.objects;
create policy "pebbles_voice_owner_delete" on storage.objects
  for delete using (
    bucket_id = 'pebbles-voice'
    and (storage.foldername(name))[1] = auth.uid()::text
  );
