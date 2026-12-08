-- Voice notes (#1727), part 5: a voice file cannot be deleted while a note references it.
--
-- The whole-stack review found two windows in which a client deletes the file
-- of a voice note that the database still holds:
--   * a lost response: save_moment commits, but the client never sees the
--     answer (timeout, app killed). Every remaining client exit (remove the
--     pending voice, discard, cancel) then deletes the file the committed
--     moment references.
--   * a stale draft: a capture draft restored later still names a pending
--     voice that has since been saved, and its cleanup deletes the same file.
-- Ordering on every client is correct when the response arrives; these
-- windows are not ordering bugs a client can close. So the bucket closes them:
-- the owner's delete policy now refuses an object while a voice_notes row
-- names it, by storage_path or by the voice id in the second folder segment
-- (the same two matches list_orphan_voice_files uses to protect a file).
--
-- Every legitimate client delete happens after the row is gone: replacing a
-- voice (save_moment deletes the old row, then the client removes the old
-- file), `remove_voice` (same), and delete_moment (the moment, and its row by
-- cascade, are deleted before the client removes `voice_storage_paths`). An
-- unsaved upload has no row, so its cleanup still goes through. The service
-- role bypasses RLS, so the orphan sweep (sweep-orphan-snaps, which only lists
-- unreferenced files anyway) and the delete-account edge function are
-- unaffected.
--
-- A refused delete is silent on the client: Storage `remove` answers an
-- object hidden by RLS with an empty list, not an error. That is the intended
-- outcome here; a file wrongly kept is swept once its row goes.
--
-- `objects.name` is qualified inside the subquery on purpose: unqualified,
-- a future voice_notes.name column would capture the reference. The rest of
-- the policy is identical to 20261208000346_voice_notes.sql.
--
-- STANDING-RULE CHECK: not a purge_account re-emission (no function body is
-- re-emitted at all), and no emotion or domain is inserted, so
-- sync_achievement_catalog() does not apply.

drop policy if exists "pebbles_voice_owner_delete" on storage.objects;
create policy "pebbles_voice_owner_delete" on storage.objects
  for delete using (
    bucket_id = 'pebbles-voice'
    and (storage.foldername(name))[1] = auth.uid()::text
    and not exists (
      select 1 from public.voice_notes vn
      where vn.storage_path = objects.name
         or vn.id::text = lower((storage.foldername(objects.name))[2])
    )
  );
