# Voice notes on a moment — design

Step 1 of three for voice in Pebbles (#1727 database, #1728 iOS, #1729 Android, #1730 web; milestone M71). Agreed in conversation on 2026-12-08. iOS leads; Android mirrors it afterwards under its own issue; web gets playback only, under its own issue.

## Why

Some things are easier to say than to type, and a voice carries what words on a page do not. The maintainer wants a pebble to be able to hold a short recording of their own voice, a spoken journal entry, and to **listen to it again** months later. The recording is a keepsake of the same rank as the photo, not a disposable way to enter text.

The recording is time-boxed on purpose. A hard cap keeps a vocal from becoming a ramble and pushes people to cut their day into several pebbles.

## The three steps (context, only step 1 is specified here)

1. **Voice note** (this document): record, keep, replay. Private to its owner.
2. **Transcript**: the voice note also becomes text, on the device where possible. Later.
3. **Tell your day**: one longer narration, cut at spoken break words ("ensuite", "puis", "après"), proposed as several pebbles with a title, a description and suggested domains and emotions, with as little LLM as possible. Each proposed pebble leaves with its own slice of the audio, so the per-note cap of step 1 is also step 3's cutting rule. Later.

Step 1 must not close the door on 2 and 3. That is why the voice note gets its own table (see Approaches).

## Goals

- Record one voice note, at most 60 seconds, on a moment.
- Start a moment with the voice ("Voice" entry in the Capture chooser), or add a voice to a moment that started from a photo or from text.
- Replay it from the moment page while composing, and from the pebble detail afterwards.
- Replace it by recording again; remove it.
- Only the owner can hear it.
- The audio is deleted with the moment and with the account.

## Non-goals

- Transcript, speech-to-text, cutting a narration into pebbles (steps 2 and 3).
- Trimming, editing, or more than one voice note per moment.
- Recording on web. Recording on Android in this work (own issue, mirrors iOS 1:1).
- Voice on Home's one-shot quick moment.
- **Sharing a voice with connections.** Decided in principle (see Decisions 4) but built later, in its own project together with photo sharing.
- Importing an audio file from elsewhere.

## Anti-goals

- A voice note audible by anyone but its owner, in this work. No cross-user or anon path returns it or can fetch its file, whatever the pebble's visibility.
- Audio sent to any third-party service.
- A recording that can exceed the cap, by any path.

## Decisions (the maintainer's)

1. **The voice is kept and replayed.** It belongs to the moment like a photo does.
2. **Time-boxed.** One voice note per moment. The cap value (60 s) is a proposal the maintainer did not contest; see "My calls".
3. **Two ways in.** A "Voice" entry in the Capture chooser next to Photo, Camera and Just write; and an "add a voice" control on the moment page when the moment started another way. A photo and a voice can sit on the same moment.
4. **Private now, shareable with connections later.** The intent: each voice note gets a "Share the voice" switch, off by default; a connection hears it only when the switch is on and the owner's pebble is `private` or `public`; never public. **Not built here.** The review found that a connection sees no media at all today (`snaps_select` is owner-only, `v_moments_full` returns empty `snaps` cross-user), so a shared voice would be the first cross-user media and would arrive without the photo it comments. The maintainer chose to ship the voice private and design sharing as its own project, with photos. The `shared` column exists from day one, always false, so nothing is redone.
5. **A voice alone makes a moment.** Like a photo, a voice note is enough to save a moment without a name.
6. **Its own table and bucket** (Approach 2 below).

## Approaches

1. **Extend `snaps` with a kind.** Reuses the quota, sweep and purge. Rejected: `snaps` is image-shaped (original + thumb, JPEG only, `max_media_per_pebble`) and every photo reader on four surfaces would have to learn to skip audio.
2. **A dedicated `voice_notes` table and a private bucket.** More plumbing now (bucket, orphan sweep, account purge, harness), but duration and the share switch have a home, and steps 2 and 3 add columns or rows without touching photos. **Picked.**
3. **Two columns on `moments`.** Fastest. Rejected: sharing, the transcript and slices would force the table of approach 2 soon after.

## How it works today (what this touches)

- A **moment** is what happened (name, description, date, snaps). A **pebble** is one person's completion of it and carries `visibility` (`secret` / `private` / `public`). `private` means the owner's connections (`pebbles_select` policy, `20261007140000_block_severs_public_reads.sql`).
- Photos: `public.snaps` hangs off the moment; files live in the private bucket `pebbles-media` at `{user_id}/{snap_id}/…`, owner-only object policies (`20260426000001_pebbles_pictures.sql`).
- `save_moment(payload jsonb)` is the single writer for a moment; a key that is absent leaves that part untouched (`private.jsonb_has`). `delete_moment_media(snap_id)` removes a snap row and returns its path so the client deletes the file.
- Orphan files are swept by the `sweep-orphan-snaps` edge function over `list_orphan_snap_files`; account deletion empties `pebbles-media/{user_id}/` in the `delete-account` edge function, and `purge_account` clears rows.
- iOS: `Features/Capture` (chooser and flow), `Features/PebbleMedia` (photo pipeline, `PebbleSnapRepository`, `SnapUploadCoordinator`), `Features/Record`.

## Design

### Database (one backend issue, lands first)

**Table `public.voice_notes`**

| Column | Type | Notes |
|---|---|---|
| `id` | uuid pk | client-generated, like `snaps.id` |
| `moment_id` | uuid, **unique**, fk → `moments(id)` on delete cascade | one voice note per moment |
| `user_id` | uuid, fk → `auth.users(id)` | the owner |
| `storage_path` | text not null | `{user_id}/{id}/voice.m4a` |
| `duration_ms` | integer not null, check `between 1000 and 60000` | declared by the client |
| `shared` | boolean not null default false | reserved for the later sharing project; no writer sets it and no reader acts on it in this work |
| `created_at` | timestamptz not null default now() | |

RLS on, owner-only for direct access; all writes go through RPCs.

**Bucket `pebbles-voice`**: private, `audio/mp4` only, 1 MB hard cap (a 60 s note is expected under 400 KB). Owner-scoped select / insert / delete object policies copied from `pebbles-media`, no update.

**Writing: `save_moment` gains two keys.** The house convention holds: an absent key and an explicit JSON `null` both mean "leave untouched" (`private.jsonb_has`), because the Swift and Kotlin encoders emit nulls.
- `voice`: object `{ id, storage_path, duration_ms }` sets the moment's voice note; a different `id` replaces the previous one (delete-then-insert inside the RPC). Absent or `null`: untouched.
- `remove_voice`: `true` removes the voice note. Absent, `null` or `false`: untouched. Sending both `voice` and `remove_voice: true` is rejected.
The RPC rejects a path that is not exactly `{caller id}/{voice id}/voice.m4a` and a duration outside 1–60 s (`invalid_voice`, 22023). The `moment_empty` rule becomes "a name, a snap or a voice" and is checked after the removal, so removing the voice of an unnamed, photo-less moment fails and rolls back. The file of a replaced or removed note is deleted by the client through the Storage API after the save succeeds; anything missed is an orphan for the sweep. `delete_moment` also returns the voice file's path, under its own key, so the client can delete it from the right bucket.

**Reading (owner):** every owner-side reader that returns a moment's snaps also returns `voice` as `{ id, storage_path, duration_ms }` or an explicit `null` (today that is `v_moments_full`). `path_moments` gains a `has_voice` boolean so the Path can mark a moment that carries a voice. On a cross-user row `voice` is always `null`, as `snaps` is always empty.

**Housekeeping, same change:**
- orphan sweep covers `pebbles-voice` (a sibling list function and the edge function extended);
- `delete-account` empties `pebbles-voice/{user_id}/`;
- `purge_account` handles `voice_notes`, and `verify-account-purge.ts` gains its seed and zero-row assertion (standing rule). `purge_account` is re-emitted with in-body append markers: diff against the latest body before writing.
- regenerate `database.ts`.

**Harness:** the RLS denial harness gains the voice cases: a stranger, anon and a connection can read neither a `voice_notes` row nor a `pebbles-voice` object.

### iOS (the lead surface)

**Recording**
- Microphone permission asked the first time the user taps record, with a usage description in French and English. Denied: a short explanation and a link to Settings; the rest of Capture is unaffected.
- AAC, mono, in an `.m4a` container, at a bitrate that keeps 60 s under 400 KB.
- A visible countdown from 60 s. At zero the recording stops by itself and is kept. A recording under 1 s is discarded.
- An interruption (a call, the app going to the background) stops the recording and keeps what was said.
- The upload mirrors photos exactly: photos upload at pick time through `SnapUploadCoordinator`, so a voice uploads when the recording stops and is kept, and `save_moment` then references it. The capture draft keeps the uploaded reference the way `CaptureDraftAutosaver.savedSnap` does; a recording still uploading when the app dies is lost, as a photo pick is. No device-local audio store. The orphan sweep gives a voice file the same grace a snap file gets.

**Capture chooser: "Voice"**

```
Photo · Camera · Just write · Voice
                               │
                 recorder (countdown, stop)
                               │
Moment page   [ ▶ 0:42 ────────  ↻ redo  ✕ ]
              Name · When · Words
```

**Moment page, arrived by photo or text:** an "add a voice" control opens the same recorder. Once recorded, the same player row appears. Redo replaces after a confirmation; ✕ removes after a confirmation. `EditMomentSheet` offers the same controls on an existing moment.

**A voice-only moment** can be saved with no name, as a photo-only moment can. Wherever a moment's name is shown and missing, it follows what an unnamed photo moment shows today.

**Playback:** a player row (play / pause, elapsed over total, a scrubbable progress line) on the moment page and on the pebble detail. Playing is always a tap, never automatic. It plays through the speaker even with the silent switch on, since the user asked for it, and stops when the screen is left.

### Other surfaces

- **Android and web today** must ignore the new `voice` key without failing. Verified with real payloads (non-null and explicit null) replayed through each surface's decoder, per the cross-surface rule.
- **Android mirror** and **web playback** are separate issues written from this document.

### Privacy and store declarations (same PR as iOS recording)

Voice is a new kind of user data and a new permission: `Data safety: changed`.
- Play CSV: `PSL_AUDIO` collected, optional, purpose app functionality.
- iOS privacy manifest: audio data, app functionality, linked to the user, not tracking.
- `/docs/data-safety` (en, fr) describes it; `lib/docs/data-safety.test.ts` must pass.
- Privacy policy: new data, so the version moves from 1.5.0 to 1.6.0 (`LegalVersions` on iOS, Android and web move with it, which asks every user to accept the policy again), en and fr, naming the voice notes, where they are stored, that only their author can hear them, and that they go with the account.
- The maintainer imports the CSV in Play Console and updates the App Store privacy labels before the build ships.

### Parts, in order

1. **Backend: voice notes contract** — table, bucket, `save_moment`, owner readers, sweep, purge, harnesses.
2. **iOS: record and replay, private** — recorder, both entries, player, redo/remove, privacy declarations.

Then the Android and web issues. Arkaik: new data model, endpoint changes and views recorded through `arkaik-mcp` in the parts that introduce them. One decision-log entry: voice notes are their own table and bucket, private to their owner until the sharing project.

## My calls (not the maintainer's; correct any of them)

- **60 seconds** as the cap, 1 second as the floor. Proposed, not contested.
- AAC mono `.m4a`, 1 MB bucket cap, path `{user_id}/{id}/voice.m4a`.
- The voice hangs off the **moment**, like snaps.
- Redo and remove ask for confirmation, since the previous recording cannot be recovered.
- Playback ignores the silent switch and never autoplays.
- Android and web playback are out of this work and get their own issues.
- No voice on Home's quick moment.
- The duration is trusted from the client; the bucket's size cap is the server-side backstop.
- Removal is a `remove_voice: true` key in `save_moment`, not `voice: null`, to keep the project's "null means untouched" convention and to keep the removal atomic with the `moment_empty` check.
- The player's pause control uses the `stopCircle` glyph: the icon set has no pause glyph today. A pause glyph is a follow-up for the icon package.
- The French microphone usage description needs a new `InfoPlist.xcstrings`; the two existing usage descriptions are English only and stay as they are.
- While recording or playing a voice, the audio session leaves the app's ambient category and returns to it afterwards (`AudioService` owns the ambient setting).

## Left to the builder

- An unnamed voice-only moment has no photo to stand for it on the Path and Home: it needs a voice mark there. Follow the row's existing layout.
- The exact recorder and player look. If the maintainer wants to choose it, that is a short design exploration before part 2; otherwise follow the moment page's existing rows and the icon set.
- Local caching of the owner's downloaded voice, bitrate and sample rate within the size budget.
- Whether the sweep is one function over two buckets or two functions.
- Test plan per part (Swift Testing on iOS; contract and denial harnesses on the backend).
