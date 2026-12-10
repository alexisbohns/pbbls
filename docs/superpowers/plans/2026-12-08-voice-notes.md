# Voice Notes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A moment can hold one voice note of at most 60 seconds, recorded and replayed on iOS, private to its owner.

**Architecture:** A dedicated `voice_notes` table and private `pebbles-voice` bucket mirror `snaps` / `pebbles-media`. `save_moment` stays the single writer (`voice`, `remove_voice` keys); `v_moments_full` and `path_moments` return the voice to its owner. On iOS a `Voice/` folder under `Features/PebbleMedia` mirrors the photo pipeline unit for unit (repository, upload coordinator, form model), plus a recorder and a player.

**Tech Stack:** Postgres / Supabase (migrations, Storage, Deno edge functions, tsx harnesses), SwiftUI + AVFoundation + Swift Testing (never XCTest), Vitest (web), JUnit (Android).

**Spec:** `docs/superpowers/specs/2026-12-08-voice-notes-design.md` — read it before any task.

## Global Constraints

- Cap **60 000 ms**, floor **1 000 ms**. One voice note per moment.
- File: AAC mono `.m4a`, content type `audio/mp4`, under 400 KB for 60 s. Bucket hard cap **1 048 576** bytes.
- Path: exactly `{user_id}/{voice_id}/voice.m4a`, all lowercase.
- Payload nulls: absent and explicit `null` both mean "untouched" (`private.jsonb_has`). Never give `null` a meaning.
- Nobody but the owner reads a `voice_notes` row or a `pebbles-voice` object. `shared` is written by nothing.
- Never Docker (maintainer rule). Validate SQL on the native Homebrew `postgresql@16`; `db:push` to the linked project needs the maintainer's yes in the session; types via `db:types:remote`.
- `purge_account` re-emission: copy the latest body verbatim (`20261030090300_achievements_purge_admin.sql:11`), keep the `>>> APPEND new per-user tables` marker.
- iOS: en + fr for every string, no `New`/`Stale` catalog entry; never edit `PbblsGlyph.swift`; reference images are re-baselined on CI only (label `rebaseline-ios-screenshots`); one dedicated simulator and a private `-derivedDataPath` for this worktree.
- Never write a Kritik finding id in a PR body. No `## Lab Note`.
- Branch names: `type/<issue>-description`; the iOS branches carry `-ios` in the slug.

## Parts (one branch, one PR each; a `gh stack`, bottom first)

| Part | Branch | Tasks |
|---|---|---|
| 1. Backend contract | `feat/1727-voice-notes-contract` | 1–5 |
| 2. iOS voice core (no UI) | `feat/1728-voice-core-ios` | 6–9 |
| 3. iOS record and replay | `feat/1728-voice-capture-ios` | 10–14 |
| 4. Declarations | `feat/1728-voice-declarations-ios` | 15–16 |

Issues to open first (maintainer confirms labels and milestone): `[Feat] Voice notes: database contract` (`feat`, `db`, `supabase`), `[Feat] Voice notes on iOS` (`feat`, `ios`), `[Feat] Voice notes on Android` (`feat`, `android`), `[Feat] Voice note playback on web` (`feat`, `web`).

## Review Focus

1. **Microphone refused, now or earlier in Settings** → the recorder explains and links to Settings; Capture stays usable. (Task 8)
2. **A call or backgrounding interrupts the recording** → it stops and keeps what was said if ≥ 1 s. (Task 8)
3. **Upload fails or is still running at Save** → Save is blocked with the photo flow's message; Retry works; nothing references a file that is not there. (Task 9)
4. **The file is gone or the signed URL fails at play time** → the row says the voice is unavailable; the moment still opens and edits. (Task 13)
5. **A malformed `voice` object from the server** → the moment still decodes, with no voice. (Task 6)

---

## Part 1 — Backend contract

### Task 1: Table, bucket, policies

**Files:**
- Create: `packages/supabase/supabase/migrations/<ts>_voice_notes.sql` (`npm run db:migration:new --workspace=packages/supabase -- voice_notes`)
- Modify: `packages/supabase/scripts/rls-expectations.json` (entry next to `public.snaps`, :880)
- Modify: `packages/supabase/scripts/verify-rls-denial.ts` (`seedWorld`, :424)

**Interfaces:**
- Produces: `public.voice_notes(id uuid pk, moment_id uuid unique → moments on delete cascade, user_id uuid → auth.users, storage_path text not null, duration_ms integer not null check (duration_ms between 1000 and 60000), shared boolean not null default false, created_at timestamptz not null default now())`; bucket `pebbles-voice`.

- [ ] **Step 1: Registry entry first.** Add `public.voice_notes` to `rls-expectations.json`, copied from the `public.snaps` entry: anon all `none`, authenticated all `own`, `seed: {via: rpc, name: save_moment}`, `key: {"id": "$voice"}`, `forge: {user_id: "$A", moment_id: "$moment", storage_path: "rls-probe.m4a", duration_ms: 2000}`, `update: {duration_ms: 3000}`.
- [ ] **Step 2: Migration.** Table as above; RLS enabled with `voice_notes_select/_insert/_update/_delete`, each `user_id = (select auth.uid())`, the FK and index choices copied from `snaps` (`20260411000001_core_tables.sql:83`, :215). Bucket insert copied from `20260426000001_pebbles_pictures.sql:22` with `('pebbles-voice','pebbles-voice', false, 1048576, array['audio/mp4'])`; three object policies `pebbles_voice_owner_select/_insert/_delete` with the same condition on `bucket_id = 'pebbles-voice'`; no update policy. Header comment states the standing-rule check ("not a purge_account re-emission; purge handled in <ts>_voice_notes_housekeeping").
- [ ] **Step 3: Verify on local Postgres.** Replay the migration chain on `postgresql@16` (memory note "Validate migrations on a native local Postgres"). Expected: applies clean; `\d public.voice_notes` shows the unique index on `moment_id` and the check.
- [ ] **Step 4: Commit** — `feat(db): add voice_notes table and pebbles-voice bucket`

### Task 2: `save_moment` and `delete_moment`

**Files:**
- Create: `packages/supabase/supabase/migrations/<ts>_voice_notes_writers.sql`
- Modify: `packages/supabase/scripts/verify-moments.ts` (and its header's `Summary: passed=33`)
- Modify: `packages/supabase/scripts/verify-rls-denial.ts` (`seedWorld` saves a voice and sets `ctx "voice"`)

**Interfaces:**
- Produces, `save_moment(payload jsonb) returns uuid`, new keys:
  - `voice: { id: uuid, storage_path: text, duration_ms: int }` → delete the moment's row, insert this one. Raises `invalid_voice` (22023) when it is not an object, when `storage_path <> lower(auth.uid()::text || '/' || id::text || '/voice.m4a')`, or when `duration_ms` is not in 1000–60000.
  - `remove_voice: true` → delete the moment's row. With a `voice` object in the same payload: `invalid_payload` (22023).
  - `moment_empty` (P0001) now raised only when name is null **and** no snap **and** no voice note, checked last.
- Produces, `delete_moment(p_moment_id uuid) returns jsonb`: adds `voice_storage_paths` (text array, `[]` when none) beside `storage_paths`.

- [ ] **Step 1: Failing harness checks** in `verify-moments.ts`, using a real uploaded object path shape (`${userId}/${voiceId}/voice.m4a`):
  - voice-only moment, no name → returns an id; `v_moments_full.voice` row check is Task 3.
  - `voice: null` on an existing voiced moment → note still there.
  - `remove_voice: true` on a named moment → note gone; on an unnamed, snap-less moment → `moment_empty`, note still there.
  - replace with a new id → one row, the new id.
  - path with another user's id, path `…/original.jpg`, `duration_ms` 999 and 60001 → `invalid_voice`.
  - `voice` + `remove_voice: true` → `invalid_payload`.
  - `delete_moment` → `voice_storage_paths` holds the path.
- [ ] **Step 2: Run** `npm run db:verify:moments --workspace=packages/supabase` against the local database. Expected: the new checks FAIL.
- [ ] **Step 3: Migration.** Re-emit `save_moment` and `delete_moment` from `20261012090100_moments_split_writers.sql` (:66, :318) verbatim plus the above; re-state the revokes and grants (:379–390). `voice` present is `private.jsonb_has(payload, 'voice')`; `remove_voice` true is `coalesce((payload->>'remove_voice')::boolean, false)`.
- [ ] **Step 4: Run** the harness. Expected: PASS, summary count updated in the header.
- [ ] **Step 5: Commit** — `feat(db): save_moment writes and removes a voice note`

### Task 3: Readers

**Files:**
- Create: `packages/supabase/supabase/migrations/<ts>_voice_notes_readers.sql`
- Modify: `packages/supabase/scripts/verify-moments.ts`

**Interfaces:**
- Produces: `v_moments_full.voice jsonb` (last column): `{ "id", "storage_path", "duration_ms" }` or SQL null. `path_moments()` gains `has_voice boolean` (last column).

- [ ] **Step 1: Failing checks:** owner row of a voiced moment has `voice.id`, `voice.storage_path`, `voice.duration_ms` and **no** `shared` key; a moment without a voice has `voice === null`; a connection reading the owner's `private`-pebble moment through `v_moments_full` gets `voice === null`; `path_moments` returns `has_voice` true / false.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Migration.** `create or replace view public.v_moments_full` from `20261012090200_moments_split_readers.sql:70` with the column appended as a subquery on `public.voice_notes` (invoker RLS gives null cross-user); keep `security_invoker`, grants and comment (extend the comment: voice is null on cross-user rows). `path_moments`: `drop function` then `create` from `20261018120000_path_moments_souls.sql:5` with `has_voice`, re-grant, re-comment.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(db): return the voice note to its owner`

### Task 4: Sweep, account deletion, purge

**Files:**
- Create: `packages/supabase/supabase/migrations/<ts>_voice_notes_housekeeping.sql`
- Modify: `packages/supabase/supabase/functions/sweep-orphan-snaps/sweep.ts`, `sweep.test.ts`
- Modify: `packages/supabase/supabase/functions/delete-account/index.ts` (:52, :114–137, :161–182, header :6–8)
- Modify: `packages/supabase/scripts/verify-account-purge.ts` (:117, :187, :280, :309, :828, :850, :1019), `verify-orphan-snap-sweep.ts`, `rls-expectations.json` (:1580)

**Interfaces:**
- Produces: `public.list_orphan_voice_files(p_min_age_seconds integer default 86400, p_owner uuid default null) returns table(name text, size bigint, created_at timestamptz)`, service_role only.
- Produces (sweep.ts): `export const TARGETS = [{ fn: "list_orphan_snap_files", bucket: "pebbles-media" }, { fn: "list_orphan_voice_files", bucket: "pebbles-voice" }] as const`. `SweepResult` keeps its seven summed top-level fields and gains `by_bucket: Record<string, { candidate_count, candidate_bytes, deleted_count, bytes_freed }>`. `BUCKET` is removed.
- Produces (delete-account): `const BUCKETS = ["pebbles-media", "pebbles-voice"]`; `listAllFiles(admin, bucket, userId)`.

- [ ] **Step 1: Failing Deno tests** in `sweep.test.ts`: the fake client receives both rpc names in order; `remove` is called on the matching bucket for each; summed fields equal the sum of `by_bucket`; an rpc error on the second target fails the run (same `SweepError` as today).
- [ ] **Step 2: Run** `npm test --workspace=packages/supabase`. Expected: FAIL.
- [ ] **Step 3: Implement** the loop in `runSweep`; adjust `SweepClient.rpc`'s `fn` type to the union.
- [ ] **Step 4: `delete-account`:** run step 2 once per bucket in `BUCKETS`; any bucket failing returns the same 500.
- [ ] **Step 5: Migration.** `list_orphan_voice_files` from `20261012090300…:952` with bucket `pebbles-voice`, joining `public.voice_notes` on `id` (segment 2) and on `storage_path = c.name`. Re-emit `purge_account` verbatim from `20261030090300…:11` adding, beside the snaps delete (:91–113), `delete from public.voice_notes where user_id = p_user_id;` and `v_counts || jsonb_build_object('voice_notes', v_n)`. Add the function's `service-only` registry entry.
- [ ] **Step 6: Purge harness.** Seed: upload one byte to `pebbles-voice/${sellerId}/${voiceId}/voice.m4a` (`contentType: "audio/mp4"`) and pass `voice` in the seller's `save_moment`. Assert `["voice_notes", 0]` in `expectedPurged`, `["voice_notes", "user_id"]` in `sellerScoped`, and "voice storage prefix empty"; `listStorageFiles` and `forceCleanup` take the bucket.
- [ ] **Step 7: Run** `bash .github/scripts/check-migration-reemissions.sh` (as `supabase.yml:323` does) and the Deno tests. Expected: PASS. `db:verify:purge` and `db:verify:sweep` need the service role: run them against the linked project after the push in Task 5.
- [ ] **Step 8: Commit** — `feat(db): sweep, purge and delete voice files`

### Task 5: Push, types, foreign payloads, denial probes

**Files:**
- Modify: `packages/supabase/types/database.ts` (generated)
- Modify: `packages/supabase/scripts/verify-rls-denial.ts` (new storage probe)
- Modify: `apps/android/app/src/test/kotlin/app/pbbls/android/core/model/MomentProductionPayloadTest.kt`
- Modify: `apps/web/lib/data/__fixtures__/moments-captured.ts`, `apps/web/lib/data/moment-row.test.ts`

- [ ] **Step 1: Ask the maintainer**, then `npm run db:push --workspace=packages/supabase` and `npm run db:types:remote --workspace=packages/supabase`. Check the `database.ts` diff holds only `voice_notes`, the two views/functions and `list_orphan_voice_files`.
- [ ] **Step 2: Denial probes.** In `verify-rls-denial.ts`, after `seedWorld`, add storage probes for A's voice object: anon, stranger B **and connection C** each get no row from `storage.objects` and a failed `createSignedUrl` / `download`; C also gets no `voice_notes` row. Run `npm run db:verify:rls --workspace=packages/supabase`. Expected: PASS.
- [ ] **Step 3: Capture two real bodies** from the linked project as the owner: a `v_moments_full` row with a voice and one with `voice: null`, and a `path_moments` row with `has_voice`. Paste them verbatim, never reformatted.
- [ ] **Step 4: Android test** `voice key is ignored by today's decoder`: both bodies decode to a `MomentDetail` equal to the same body without the key. **Web test** `momentFromViewRow ignores voice`: same assertion, plus the fixture byte-length constants.
- [ ] **Step 5: Run** `npm run test --workspace=apps/web`, `npm run test --workspace=@pbbls/android`, `npm run db:verify --workspace=packages/supabase`, then `db:verify:purge` and `db:verify:sweep`. Expected: all PASS.
- [ ] **Step 6: Arkaik** (`arkaik-mcp`; if unavailable, stop and say so): data model `voice_notes`, the changed endpoints, status `development`. **Decision log:** one entry, "Voice notes are their own table and bucket, private to their owner; removal is `remove_voice`, never `voice: null`".
- [ ] **Step 7: Commit** — `test(db): prove the voice contract across surfaces`. PR body: `Data safety: no change` (nothing collects yet).

---

## Part 2 — iOS voice core (no UI)

All new files under `apps/ios/Pebbles/Features/PebbleMedia/Voice/`; tests under `apps/ios/PebblesTests/Voice/`. Test command for every task:
`cd apps/ios && xcodegen generate && xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=<this worktree's simulator>' -derivedDataPath <private path> -only-testing:PebblesTests/<Suite>`; lint `swiftlint`.

### Task 6: Models, decoding, payload

**Files:**
- Create: `Voice/Models/VoiceNote.swift`, `Voice/Models/VoiceLimits.swift`
- Modify: `Features/Path/Models/MomentDetail.swift` (:99), `MomentSummary.swift`, `SaveMomentPayload.swift`, `Services/MomentsService.swift` (:13), `Services/MomentDeletion.swift` (:15–20)
- Test: `PebblesTests/Voice/VoiceNoteDecodingTests.swift`, `PebblesTests/Moments/MomentFixtures+Captured.swift` (add the Task 5 bodies, byte for byte)

**Interfaces:**
- Produces:
  - `enum VoiceLimits { static let maxMs = 60_000; static let minMs = 1_000 }`
  - `struct VoiceNote: Decodable, Equatable { let id: UUID; let storagePath: String; let durationMs: Int }` (keys `id`, `storage_path`, `duration_ms`)
  - `MomentDetail.voice: VoiceNote?`; `MomentSummary.hasVoice: Bool` (missing key → `false`)
  - `SaveMomentPayload.Voice: Encodable, Equatable { let id: UUID; let storagePath: String; let durationMs: Int }`; `var voice: Voice?`; `var removeVoice: Bool?` — both `encodeIfPresent`.
  - `MomentsService.detailColumns` gains `voice`. `MomentDeletion` removes `voice_storage_paths` from `pebbles-voice` after `delete_moment`, best-effort.

- [ ] **Step 1: Failing tests**
  - `decodesCapturedVoice`: the captured voiced body → `detail.voice?.durationMs` equals the captured value.
  - `explicitNullVoiceIsNil`, `missingVoiceKeyIsNil`.
  - `malformedVoiceDoesNotFailTheMoment` (Review Focus 5): `"voice": {"id": "nope"}` → `detail.voice == nil`, `detail.name` intact.
  - `summaryWithoutHasVoiceIsFalse`.
  - `payloadOmitsVoiceKeysWhenNil`: encoded JSON has neither `voice` nor `remove_voice`.
  - `payloadEncodesVoice`: keys `id`, `storage_path`, `duration_ms`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** `voice` decodes with `try?` inside `MomentDetail.init(from:)`.
- [ ] **Step 4: Run, expect PASS. Commit** — `feat(ios): decode and encode a moment's voice note`

### Task 7: Storage repository

**Files:**
- Create: `Voice/PebbleVoiceRepository.swift`
- Test: `PebblesTests/Voice/VoicePathTests.swift`

**Interfaces:**
- Produces:
  ```swift
  @MainActor protocol PebbleVoiceRepositoryProtocol {
      func upload(fileURL: URL, voiceId: UUID, userId: UUID) async throws
      func deleteFile(storagePath: String) async          // best-effort, logs, never throws
      func signedURL(storagePath: String) async throws -> URL
  }
  enum VoicePath { static func make(userId: UUID, voiceId: UUID) -> String }  // "{user}/{voice}/voice.m4a", lowercased
  ```
  `struct PebbleVoiceRepository` — bucket `pebbles-voice`, content type `audio/mp4`, signed-URL TTL 3600, shaped like `PebbleSnapRepository.swift:27`.

- [ ] **Step 1: Failing test** `pathIsLowercasedAndExact`: an uppercase-UUID pair yields `"<lower user>/<lower voice>/voice.m4a"`.
- [ ] **Step 2–4: Fail, implement, pass. Commit** — `feat(ios): add the voice storage repository`

### Task 8: Recorder

**Files:**
- Create: `Voice/VoiceRecorder.swift`, `Voice/VoiceAudioSession.swift`
- Test: `PebblesTests/Voice/VoiceRecorderTests.swift`

**Interfaces:**
- Produces:
  ```swift
  struct RecordedVoice: Equatable { let fileURL: URL; let durationMs: Int }
  @MainActor protocol VoiceCapturing: AnyObject {       // the AVAudioRecorder seam
      func requestPermission() async -> Bool
      func begin(to url: URL) throws
      func end() -> Int                                  // recorded ms
      var onInterruption: (() -> Void)? { get set }
  }
  @MainActor @Observable final class VoiceRecorder {
      enum State: Equatable { case idle, recording, finished(RecordedVoice), denied, failed }
      private(set) var state: State
      private(set) var remainingSeconds: Int             // 60 … 0
      init(capture: VoiceCapturing, clock: any Clock<Duration> = ContinuousClock())
      func start() async
      func stop()
      func discard()                                     // deletes the temp file, back to .idle
  }
  enum VoiceAudioSession { static func beginRecording() throws; static func beginPlayback() throws; static func restoreAmbient() }
  ```
  The real `VoiceCapturing` records AAC mono, 22 050 Hz, 48 kbps, to a temp `.m4a`. `restoreAmbient()` sets `.ambient, [.mixWithOthers]` as `AudioService.swift:38` does.

- [ ] **Step 1: Failing tests** (fake capture, test clock)
  - `stopsItselfAtTheCap`: after 60 s of clock, `state == .finished` with `durationMs == 60_000`, `remainingSeconds == 0`.
  - `underOneSecondIsDiscarded`: `end()` returns 800 → `state == .idle`, temp file removed.
  - `refusedPermissionIsDenied` (Review Focus 1): `requestPermission()` false → `.denied`, `begin` never called.
  - `interruptionKeepsWhatWasSaid` (Review Focus 2): `onInterruption` after 12 s → `.finished`, `durationMs == 12_000`.
  - `interruptionUnderOneSecondDiscards`.
  - `beginThrowingIsFailed`.
- [ ] **Step 2–4: Fail, implement, pass. Commit** — `feat(ios): add the time-boxed voice recorder`

### Task 9: Upload coordinator and player

**Files:**
- Create: `Voice/Models/FormVoice.swift`, `Voice/VoiceUploadCoordinator.swift`, `Voice/VoicePlayer.swift`
- Test: `PebblesTests/Voice/VoiceUploadCoordinatorTests.swift`, `VoicePlayerTests.swift`

**Interfaces:**
- Produces:
  ```swift
  struct AttachedVoice: Equatable { enum UploadState { case uploading, uploaded, failed }
      let id: UUID; let localURL: URL?; let durationMs: Int; var state: UploadState }
  enum FormVoice: Equatable { case existing(VoiceNote); case pending(AttachedVoice) }

  @MainActor @Observable final class VoiceUploadCoordinator {
      init(repo: PebbleVoiceRepositoryProtocol, initialVoice: VoiceNote? = nil, retryDelay: Duration = .seconds(2))
      private(set) var formVoice: FormVoice?
      var isUploading: Bool; var hasFailed: Bool; var isBlocking: Bool   // uploading or failed
      func attach(_ recorded: RecordedVoice, userId: UUID)               // replaces; queues an existing note's path as detached
      func retryCurrent(userId: UUID)
      func removePending(userId: UUID) async                             // deletes its file
      func detachExisting()                                              // no RPC; queued for purgeDetached
      var removedExisting: Bool                                          // true → payload.removeVoice = true
      func payloadVoice(userId: UUID) -> SaveMomentPayload.Voice?        // only for an uploaded pending voice
      func purgeDetached() async                                         // after a successful save
      func cancelAndCleanup(userId: UUID) async
  }

  @MainActor @Observable final class VoicePlayer {
      enum State: Equatable { case idle, loading, ready, playing, paused, unavailable }
      private(set) var state: State; private(set) var progress: Double   // 0…1
      func load(local url: URL)                                          // pending voice
      func load(storagePath: String, repo: PebbleVoiceRepositoryProtocol) async
      func toggle(); func seek(to fraction: Double); func stop()
  }
  ```
  Upload policy copied from `SnapUploadCoordinator.performUpload` (:363): one automatic retry after `retryDelay`, then `.failed`; a generation counter drops a superseded recording and deletes its late upload (:213).

- [ ] **Step 1: Failing tests**
  - `attachUploadsThenIsUploaded`; `payloadVoiceIsNilWhileUploading`.
  - `failedUploadBlocksAndRetries` (Review Focus 3): repo throws twice → `hasFailed`, `isBlocking`, `payloadVoice == nil`; `retryCurrent` with a healthy repo → `.uploaded`.
  - `replacingAnExistingNoteQueuesItsPath`: after `purgeDetached()`, the fake repo saw `deleteFile` for the old path.
  - `detachExistingSetsRemovedExisting`; then `attach` clears it.
  - `supersededRecordingDeletesItsLateUpload`.
  - `playerMissingFileIsUnavailable` (Review Focus 4): repo `signedURL` throws → `state == .unavailable`.
  - `stopRestoresAmbient`.
- [ ] **Step 2–4: Fail, implement, pass. Commit** — `feat(ios): upload and play a voice note`

---

## Part 3 — iOS record and replay

### Task 10: Recorder sheet and player row

**Files:**
- Create: `Voice/VoiceRecorderSheet.swift`, `Voice/VoicePlayerRow.swift`
- Create: `apps/ios/Pebbles/Resources/InfoPlist.xcstrings`; Modify: `Resources/Info.plist` (:44), `Resources/Localizable.xcstrings`
- Test: `PebblesTests/References/VoiceReferences.swift`

**Interfaces:**
- Produces: `VoiceRecorderSheet(onDone: (RecordedVoice) -> Void, onCancel: () -> Void)`; `VoicePlayerRow(voice: FormVoice, player: VoicePlayer, onRedo: (() -> Void)?, onRemove: (() -> Void)?, onRetry: (() -> Void)?)` — nil closures hide the controls (detail screens pass nil).

Copy (en / fr):

| Key | en | fr |
|---|---|---|
| `NSMicrophoneUsageDescription` | Pebbles records your voice for the moment you are recording. | Pebbles enregistre votre voix pour le moment que vous êtes en train de noter. |
| chooser | Voice | Voix |
| add row | Add a voice | Ajouter une voix |
| recorder title | Say it | Dites-le |
| stop | Stop | Arrêter |
| redo | Record again | Réenregistrer |
| redo confirm | Record again? The current voice will be replaced. | Réenregistrer ? La voix actuelle sera remplacée. |
| remove confirm | Remove this voice? It can't be recovered. | Retirer cette voix ? Elle ne pourra pas être récupérée. |
| denied | Pebbles can't use the microphone. Allow it in Settings to record a voice. | Pebbles n'a pas accès au micro. Autorisez-le dans Réglages pour enregistrer une voix. |
| open settings | Open Settings | Ouvrir Réglages |
| unavailable | This voice can't be played right now. | Cette voix ne peut pas être lue pour le moment. |
| edit hint (replaces "A moment needs a name or a photo.") | A moment needs a name, a photo or a voice. | Un moment a besoin d'un nom, d'une photo ou d'une voix. |

Glyphs: record `microphone`, stop `stopCircle`, play `playCircle`, pause `stopCircle`, redo `againBackward`, voice mark `waveform`. Sheet: a medium-detent native sheet; the countdown is the largest element; `.denied` shows the message and the Settings link. Player row: play / pause, `m:ss / m:ss`, a draggable progress line; follows `RecordMomentStep.photoRow`'s row metrics.

- [ ] **Step 1: Reference renders** for the sheet (`recording` at 0:42 left, `denied`) and the row (`ready`, `uploading`, `failed`, `unavailable`), light and dark.
- [ ] **Step 2: Implement** both views and the strings; add `NSMicrophoneUsageDescription` to `Info.plist` in English and the French value in `InfoPlist.xcstrings`.
- [ ] **Step 3: Build** (`xcodebuild … build`), `swiftlint`; look at the local renders (never commit them).
- [ ] **Step 4: Commit** — `feat(ios): add the voice recorder sheet and player row`

### Task 11: Capture — the "Voice" entry and the moment page

**Files:**
- Modify: `Features/Record/Steps/RecordPhotoControls.swift`, `RecordMomentStep.swift` (:151), `Features/Capture/CaptureFlowView.swift` (:84, :115, :260, :361, :503, :524), `CaptureFlowModel.swift` (:45), `CaptureDraftAutosaver.swift` (:28), `Services/CaptureDraftStore.swift` (:62, :65, :110)
- Test: `PebblesTests/Features/Capture/` (model and autosaver suites), `PebblesTests/References/RecordFlowReferences.swift`

**Interfaces:**
- Consumes: Tasks 8–10.
- Produces: `RecordPhotoControls(onJustWrite:onCamera:onVoice:)`; `CaptureFlowModel.hasVoice: Bool`, `canSave == hasSnap || hasVoice || name != nil`; `RecordMomentStep` gains `voice: FormVoice?`, `player`, `onAddVoice`, `onRedoVoice`, `onRemoveVoice`, `onRetryVoice`; `CaptureDraftSnapshot.voice: CaptureDraftVoice?` (`{ id, storage_path, duration_ms }`, optional key); `CaptureDraftAutosaver.savedVoice(from: FormVoice?, userId: UUID) -> CaptureDraftVoice?` (uploaded or existing only).

- [ ] **Step 1: Failing tests**
  - `voiceAloneCanSave`.
  - `savedVoiceIsNilWhileUploading`, `savedVoiceKeepsAnUploadedVoice`.
  - `oldSnapshotWithoutVoiceStillDecodes` (a pre-change snapshot JSON).
  - `snapshotWithOnlyAVoiceIsNotEmpty`.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** "Voice" opens `VoiceRecorderSheet`; on done, `voices.attach(...)` and `model.go(to: .moment)`. The moment page shows the voice row under the photo row; "Add a voice" when there is none. Save: `payload.voice = voices.payloadVoice(userId:)`; the blocked message (:84) also covers `voices.isBlocking`; after success `voices.purgeDetached()`. Leaving the flow without saving calls `voices.cancelAndCleanup`. Restore re-seeds `.pending(... localURL: nil, state: .uploaded)`, played through the signed URL. `QuickMomentForm` is untouched.
- [ ] **Step 4: Run, expect PASS.** Build and lint.
- [ ] **Step 5: Commit** — `feat(ios): start or enrich a moment with a voice`

### Task 12: Edit an existing moment

**Files:**
- Modify: `Features/Path/EditMomentSheet.swift` (:110, :142, :244, :283), `Features/Path/Models/EditMomentDraft.swift` (:33)
- Test: the existing `EditMomentDraft` suite

**Interfaces:**
- Produces: `EditMomentDraft.canSave(hasSnap: Bool, hasVoice: Bool)`; the edit payload sets `voice` for a new recording, `removeVoice = true` when `voices.removedExisting` and nothing replaced it, neither otherwise.

- [ ] **Step 1: Failing tests:** `unnamedMomentWithOnlyAVoiceCanSave`; `removingTheOnlyThingCannotSave` (no name, no snap, voice detached → false); `payloadCarriesRemoveVoice`; `payloadCarriesNeitherKeyWhenVoiceUntouched`.
- [ ] **Step 2–4: Fail, implement** (a "Voice" section with the same row; coordinator seeded from `detail.voice`), **pass.**
- [ ] **Step 5: Commit** — `feat(ios): add, replace or remove a moment's voice`

### Task 13: Replay on the detail and mark on the Path

**Files:**
- Modify: `Features/Path/Card/BareMomentPage.swift` (:44), `Card/CardRecto.swift`, the Path row view that renders `MomentSummary` (find by its use of `firstSnapPath`)
- Test: the detail and Path reference suites under `PebblesTests/References/`

- [ ] **Step 1: Reference renders:** bare moment with a voice and no photo; card recto with a photo and a voice; a Path row with `hasVoice` and no name; the `unavailable` row on the detail (Review Focus 4).
- [ ] **Step 2: Implement.** `VoicePlayerRow` with nil closures under the photo (or in its place) on both detail faces; the player loads on first tap, never on appear, and stops on disappear. Path row: the `waveform` glyph in the row's existing accessory position when `hasVoice`; an unnamed voice-only moment shows what an unnamed photo moment shows for its title.
- [ ] **Step 3: Build, lint.**
- [ ] **Step 4: Commit** — `feat(ios): replay a voice from the moment and mark it on the path`

### Task 14: Device pass and re-baseline

- [ ] **Step 1:** On the simulator signed in to a throwaway account (memory "iOS simulator driving"): voice-only moment, photo + voice, redo, remove, kill the app mid-flow and restore, airplane mode at Save, refuse the microphone. Then on the maintainer's iPhone for real audio (memory "iOS device deploy recipe"); listen with the silent switch on.
- [ ] **Step 2:** Open the PR, add the `rebaseline-ios-screenshots` label alone, review the CI-rendered images against the mock or the neighbouring rows, including the French pass.
- [ ] **Step 3:** Arkaik: the changed views to `development`.

---

## Part 4 — Declarations

### Task 15: Store declarations and the data-safety page

**Files:**
- Modify: `docs/compliance/play-data-safety.csv` (:45, :461, :463, :464, :466), `apps/ios/Pebbles/Resources/PrivacyInfo.xcprivacy`, `apps/web/docs/data-safety/en.md`, `fr.md`, `apps/web/lib/docs/data-safety.test.ts` (:74)

- [ ] **Step 1: Test first.** In `data-safety.test.ts` move `PSL_AUDIO` into `COLLECTED` with the label "Voice notes you record" / "Les notes vocales que vous enregistrez"; leave `["PSL_MUSIC", "PSL_OTHER_AUDIO"]` in `NOT_COLLECTED` as "Music or other audio files" / "Musique ou autres fichiers audio". Run `npm run test --workspace=apps/web -- data-safety`. Expected: FAIL.
- [ ] **Step 2:** CSV `Response value`: :45 `true`, :461 `true`, :463 `false`, :464 `true`, :466 `true` (insert as text at those lines; never rewrite the file). Manifest: add `NSPrivacyCollectedDataTypeAudioData`, linked, not tracking, purpose AppFunctionality. Pages: a "Voice notes you record … Optional." line under "What we collect", the not-collected line reworded, `last_updated` to the merge date.
- [ ] **Step 3: Run** the test and `npm run verify:privacy` (iOS). Expected: PASS.
- [ ] **Step 4: Commit** — `feat(legal): declare voice notes in the store forms`

### Task 16: Privacy policy 1.6.0

**Files:**
- Modify: `apps/web/docs/privacy/en.md` (front-matter :5, §2.1 :48, §4.3 :129, §7.2 :182, §13, footer :356), `fr.md` (:38, footer :320, same sections), `apps/ios/Pebbles/Services/LegalVersions.swift` (:12), `apps/android/app/src/main/kotlin/app/pbbls/android/core/model/LegalVersions.kt` (:14), `apps/web/lib/config/consent.ts` (:9); check `packages/supabase/scripts/verify-account-purge.ts` (:600)

- [ ] **Step 1:** Policy text, French first (it is the authoritative one): voice notes are recorded only when the user records one, stored privately, audible only by their author, deleted with the moment and with the account, never used for anything but replay. Version `1.6.0`, dates set to the merge date, a §13 change-log line.
- [ ] **Step 2:** Bump the three `LegalVersions`. Run `LegalVersionsTest` (Android), the web suite and the iOS suite. Expected: PASS.
- [ ] **Step 3: Commit** — `docs(legal): privacy policy 1.6.0 names voice notes`. PR body: `Data safety: changed`, and tell the maintainer to import the CSV in Play Console and update the App Store privacy labels before the build ships, and that every user will be asked to accept 1.6.0.
- [ ] **Step 4:** Decision-log entry for the 1.6.0 bump. One journal pebble for the shipped stack (`node scripts/journal/drop-pebble.mjs`, `--size medium --valence highlight --collection iOS`).

## Not in this plan

Android recording and playback, web playback (own issues, written from the spec once Part 1 is live); sharing a voice with connections; transcript; "tell your day"; a pause glyph in the icon package.
