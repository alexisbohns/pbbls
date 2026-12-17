# Android voice notes — implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Record, keep, replay and remove one 60-second voice on a moment, on Android, with the magnéto.

**Architecture:** A platform-free engine (`VoiceRecorder`, `VoicePlayer`, `VoiceUploadCoordinator`) over thin `MediaRecorder`/`MediaPlayer` adapters in `core/data/voice`; a snapshot/intent machine and its Compose skin in `features/path/voice`; Capture, Edit moment and the moment page host it through their ViewModels.

**Tech Stack:** Kotlin, Compose Material 3, Hilt, coroutines, supabase-kt Storage, `MediaRecorder`, `MediaPlayer`, JUnit, Robolectric, Compose Preview Screenshot Testing. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-17-android-voice-notes-design.md` (and the two iOS/shared specs it names).

## Global Constraints

- iOS is the behaviour's source: `apps/ios/Pebbles/Features/PebbleMedia/Voice/`. Port behaviour and tests, write idiomatic Kotlin. Read `apps/android/CLAUDE.md` first.
- Object path `{user_id}/{voice_id}/voice.m4a`, all lowercase; content type `audio/mp4`; never upsert; refuse empty or > 1 048 576 bytes.
- AAC-LC in MP4, mono, 22 050 Hz, 48 000 bit/s. Floor 1 000 ms, cap 60 000 ms.
- `save_moment`: `voice: {id, storage_path, duration_ms}` or `remove_voice: true`, never both; an untouched voice sends neither.
- `core` never imports `features`. No `Color(0x…)`, literal corner radius or `.copy(fontSize…)` in `features` or `core/ui`.
- Strings in `values/strings.xml` and `values-fr/strings.xml`, prefix `voice_`; French copied from `apps/ios/Pebbles/Resources/Localizable.xcstrings` (tutoiement where iOS uses it, « Réglages » becomes « Paramètres »).
- No animation or clock runs while the machine is at rest. Under reduced motion the reels keep still and only the display moves.
- Gate per part: `./gradlew ktlintCheck lint testDebugUnitTest assembleDebug`. Never re-baseline screenshots locally; CI owns `validateDebugScreenshotTest`.
- Branch names carry `-android`. One logical change per commit, conventional commits, `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. The phone rotates during a take → the take goes on, same seconds, one file. (Task 5)
2. A voice replaced on a saved moment, then the save fails → the old voice is still in Storage and still referenced. (Task 2, 5)
3. A refused microphone, then allowed in Settings, then back → record works without reopening the sheet. (Task 5)
4. A moment with a voice and neither name nor photo → its page, its Path row and its edit screen all work, and it stays savable. (Tasks 1, 5, 6)
5. The voice cannot be fetched (offline) → the message shows, the rest of the page works, and play tries again. (Tasks 3, 6)

## Parts

| Part | Branch | Tasks |
|---|---|---|
| 0 | `chore/1729-compose-bom-android` | 0 |
| 1 | `feat/1729-voice-data-android` | 1, 2 |
| 2 | `feat/1729-voice-engine-android` | 3 |
| 3 | `feat/1729-voice-magneto-android` | 4 |
| 4 | `feat/1729-voice-capture-android` | 5 |
| 5 | `feat/1729-voice-page-android` | 6 |

Each branch is cut from the one above it in this table.

---

### Task 0: Compose BOM

- [x] `composeBom = "2026.12.00"`, and whatever else Lint's version checks report on untouched `main` that day (2026-12-17: Gradle 9.9.4, core-ktx 1.20.0, screenshot validation api alpha18), one commit each.
- [x] Gate green; compare failing tests with untouched `main` if any.
- [x] Commit `chore(android): bump the Compose BOM to 2026.12.00`.

### Task 1: The contract, and the two defects

**Files:** create `core/model/VoiceNote.kt`; modify `core/model/{MomentDetail,PathMoment,MomentPayloads}.kt`, `core/data/MomentWriteService.kt`, `features/path/EditMomentViewModel.kt`, the strings; create `core/data/voice/PebbleVoiceRepository.kt`, test fake `testing/FakeVoiceRepository.kt`; bind in `di/`. Tests: `MomentProductionPayloadTest`, `MomentProductionPayloadDataTest`, `MomentWriteServiceTest`, `EditMomentViewModelTest`, new `PebbleVoiceRepositoryTest`.

**Produces:**
```kotlin
@Serializable data class VoiceNote(val id: String, @SerialName("storage_path") val storagePath: String, @SerialName("duration_ms") val durationMs: Int)
// MomentDetail.voice: VoiceNote? = null ; PathMoment.hasVoice: Boolean = false ; toPathMoment() carries it
@Serializable data class VoiceSavePayload(id, storage_path, duration_ms)
// MomentSavePayload.voice: VoiceSavePayload? = null ; .removeVoice: Boolean? = null  (wire name remove_voice)

interface VoiceRepositing {
    suspend fun upload(file: File, voiceId: String, userId: String)   // throws
    suspend fun delete(storagePath: String)                           // best-effort, never throws but for cancellation
    suspend fun signedUrl(storagePath: String): String                // 1 h, absolute
}
object VoiceFiles { const val MAX_BYTES = 1_048_576; fun storagePath(userId: String, voiceId: String): String }
```

- [x] Turn the two "voice is ignored" tests into decode tests on the same captured payloads: the voiced body gives the voice's id, path and duration; `voice: null` and a missing key give null; `has_voice` true/false/missing give true/false/false. See them fail, then implement.
- [x] Payload tests on the encoded JSON: untouched voice → neither key present; new voice → `voice` object with the three snake_case keys, no `remove_voice`; removal → `remove_voice: true`, no `voice`.
- [x] `DeleteMomentResult` decodes the captured reply with `voice_storage_paths`, and an older reply without it as empty; `deleteMoment` deletes each returned voice path, even when the caller is cancelled after the RPC, and a failing delete does not fail the call.
- [x] Edit moment: a voice-only moment has content and can be saved, and its payload carries neither voice key.
- [x] `storagePath("ABC", "DEF") == "abc/def/voice.m4a"`; upload refuses an empty file and one byte over the maximum before any request.
- [x] Commits: `feat(android): decode and send a moment's voice`, `fix(android): keep a voice-only moment editable`, `fix(android): delete a moment's voice file with it`.

### Task 2: The upload coordinator

**Files:** create `core/model/FormVoice.kt`, `core/data/voice/VoiceUploadCoordinator.kt`; test `core/data/voice/VoiceUploadCoordinatorTest.kt`.

**Consumes:** `VoiceRepositing`, `VoiceNote`, `VoiceSavePayload`.

**Produces:**
```kotlin
data class RecordedVoice(val file: File, val durationMs: Int)
data class AttachedVoice(val id: String, val storagePath: String, val localFile: File?, val durationMs: Int, val state: UploadState) { enum class UploadState { UPLOADING, UPLOADED, FAILED } }
sealed interface FormVoice { val durationMs: Int; data class Existing(val voice: VoiceNote); data class Pending(val voice: AttachedVoice) }

class VoiceUploadCoordinator(repo: VoiceRepositing, scope: CoroutineScope, cleanupScope: CoroutineScope, retryDelayMillis: Long = 2_000, onLog: …) {
    val formVoice: StateFlow<FormVoice?>
    val isBlocking: Boolean; val isUploading: Boolean; val hasFailed: Boolean
    val payloadVoice: VoiceSavePayload?     // an uploaded pending voice only
    val removesExisting: Boolean            // → remove_voice, only when payloadVoice is null
    fun seedExisting(voice: VoiceNote?); fun restoreUploaded(id: String, storagePath: String, durationMs: Int)
    fun attach(recorded: RecordedVoice, userId: String); fun retry(userId: String); fun remove()
    fun beginCommit(); fun abortCommit(); suspend fun completeCommit(); fun cancelAndCleanup()
}
```
`cleanupScope` is the application scope: cleanups outlive the ViewModel. `remove()` covers both a pending voice (its file goes) and a saved one (detached, its file waits for the save). `completeCommit()` is iOS's `purgeDetached` then `markSaved` then `discardLocalFiles`, in that order.

- [x] Port every test of `apps/ios/PebblesTests/Voice/VoiceUploadCoordinatorTests.swift` that applies, same names in backticks.
- [x] Add: while committing, attach, remove and cancel change nothing; an aborted commit leaves the replaced voice's file alone and the form as it was; a 409/"Duplicate" on a retry counts as uploaded.
- [x] Commit `feat(android): the voice upload coordinator`.

### Task 3: Recording and playing

**Files:** create in `core/data/voice/`: `VoiceRecorder.kt`, `VoiceCapture.kt` (interface + `SystemVoiceCapture`), `VoiceAudioFocus.kt` (interface + system), `VoicePlayer.kt`, `VoiceEngine.kt` (interface + `SystemVoiceEngine`), `VoiceFileStore.kt` (files under `cacheDir/voice`), `VoiceMachineFactory.kt` (injectable: `recorder(scope)`, `player(scope)`); test fakes; tests `VoiceRecorderTest`, `VoicePlayerTest`, `VoiceFileStoreTest`.

**Produces:**
```kotlin
sealed interface VoiceRecorderState { data object Idle; data class Recording(val elapsedSeconds: Int); data class Finished(val voice: RecordedVoice); data object Denied; data object Failed }
class VoiceRecorder(...) { val state: StateFlow<VoiceRecorderState>
    fun start(); fun denied(); fun allowed(); fun stop(); fun interrupt(); fun discard(); fun handOver(): RecordedVoice?; fun release() }
// the permission is the UI's on Android: the host calls start() only once granted, else denied(); allowed() leaves Denied for Idle
sealed interface VoicePlayerState { Idle, Loading, Ready, Playing, Paused, Unavailable }
class VoicePlayer(...) { val state: StateFlow<VoicePlayerState>; val progress: StateFlow<Float>; val finishCount: StateFlow<Int>
    fun load(file: File); fun load(voice: VoiceNote); fun toggle(); fun play(); fun pause(); fun stop(); fun release() }
```

- [x] Port the applicable tests of `VoiceRecorderTests.swift` and `VoicePlayerTests.swift` on `kotlinx-coroutines-test` virtual time. Drop the permission-prompt and level ones.
- [x] Add: focus lost while recording keeps the take; focus refused starts nothing and reads `Failed`; focus is given back after every stop, failure and release; `stop()` on a take that the encoder reports broken (`RuntimeException` from `MediaRecorder.stop()`) discards the file and reads `Failed`; a failed fetch then a second play fetches again; the file store removes files older than a day at start and never one in use.
- [x] `SystemVoiceCapture`: `setMaxDuration(60_000)` as the hard stop, duration read from the file and clamped to 60 000. `SystemVoiceEngine`: `prepareAsync`, usage media / content speech.
- [x] Commits: `feat(android): the voice recorder`, `feat(android): the voice player`.

### Task 4: The magnéto

**Files:** create `core/designsystem/MagnetoColors.kt` (light and night), and in `features/path/voice/`: `VoiceTimeFormat.kt`, `VoiceMark.kt`, `machine/{VoiceMachineSnapshot,VoiceMachinePhases,VoiceMachineState,VoiceMachineHost}.kt`, `machine/magneto/{MagnetoTape,MagnetoSkin,MagnetoWindow,MagnetoReel,MagnetoDisplay,MagnetoKey}.kt`. Tests for phases, state, tape, display, time format, and a Compose test of the host's semantics. Previews in `app/src/screenshotTest/.../VoiceMachineScreenshots.kt`.

**Produces:**
```kotlin
enum class VoiceMachinePhase { EMPTY, RECORDING, RECORDED, PLAYING, PAUSED, FINISHED, UPLOADING, UPLOAD_FAILED, LOADING, UNAVAILABLE, DENIED }
enum class VoiceMachineIntent { RECORD, STOP, PLAY, PAUSE, REDO, RETRY_UPLOAD }
data class VoiceMachineSnapshot(phase, elapsedMs, durationMs, remainingMs, canRecord, canPlay, canStop, canRedo, date) { secondsLeft; isNearCap }
fun voiceMachinePhase(recorder: VoiceRecorderState?, player: VoicePlayerState, upload: AttachedVoice.UploadState?, playedToEnd: Boolean, hasVoice: Boolean): VoiceMachinePhase
@Stable class VoiceMachineState(recorder: VoiceRecorder?, player: VoicePlayer, …) { val snapshot; fun send(intent: VoiceMachineIntent): Boolean }
@Composable fun VoiceMachineHost(state: VoiceMachineState, onHaptic: (TapHaptic) -> Unit, modifier: Modifier)
@Composable fun VoiceMark(size: Dp, modifier: Modifier)
```
Geometry and colours come from `apps/ios/Pebbles/Features/PebbleMedia/Voice/Machine/Magneto/*.swift`, value for value. Draw in `Canvas`/`drawWithCache`; only the reels and the display read the frame clock, and only while recording or playing.

- [x] Port the applicable tests of `VoiceMachineModelTests`, `MagnetoTapeTests`, `VoiceMachineHostTests` (phase table, allowed intents, reel amounts at 0/8/42/60 s, display texts, TalkBack order and labels).
- [x] Add: at rest the host schedules no frame; at 320 dp wide the machine scales to 0.9 at least and each key still answers a press of 48 dp; digits do not follow the font scale.
- [x] Previews: every phase on Paper, and empty, recording, near cap, playing at Night. Render locally and compare side by side with `apps/ios/PebblesTests/References/__References__/VoiceMachineReferences/`.
- [x] A debug-only lab, like `SpineLabActivity`: `src/debug/kotlin/app/pbbls/android/VoiceLabActivity.kt`, its own launcher entry, the real recorder and player over the machine, no sign-in and no upload. Record, stop, listen and redo on an emulator with it.
- [x] Commits: `feat(android): the voice machine's phases and intents`, `feat(android): the magnéto`.

### Task 5: Record from Capture and Edit moment

**Files:** create `features/path/voice/{VoiceRecorderSheet,VoiceListeningSheet,VoiceChip,VoiceFormController}.kt`; modify the manifest (`RECORD_AUDIO`, and `uses-feature android.hardware.microphone required=false`), `CaptureFlow{ViewModel,Model,State,Screen}.kt`, `flow/steps/{RecordPhotoControls,RecordMomentStep}.kt`, `EditMoment{ViewModel,Screen}.kt`, `create/PebbleForm.kt`, the strings.

**Produces:** `VoiceFormController(scope, factory, coordinator)`: the one object a form's ViewModel owns for its voice (recorder, player, coordinator, which sheet is open), so Capture and Edit moment share every rule.

- [x] Behaviour as iOS's `CaptureFlowView`, `RecordPhotoControls`, `RecordMomentStep`, `EditMomentSheet`, `VoiceRecorderSheet`, `VoiceListeningSheet`: copy, order, confirmations, what is disabled when. Capture: a voice makes the moment savable, counts as input for the close dialog, blocks the save while uploading or failed, and is deleted on discard.
- [x] Sheets are `ModalBottomSheet`s that refuse the drag, the scrim and back while recording; with an unkept take these three ask to discard.
- [x] ViewModel tests: voice only → savable, payload `voice` and no `name`; keep → chip and upload; failed upload → save blocked, retry unblocks; a restored draft shows its voice and sends it; discard deletes it; edit: replace then save sends the new voice and deletes the old file after; replace then failed save deletes nothing; remove then save sends `remove_voice`; double tap on Keep attaches once.
- [x] Compose tests: recording survives a recreation; `ON_STOP` ends and keeps the take, a configuration change does not; Denied shows the message and the settings button, resume with the permission granted returns to the record key; back while recording does nothing.
- [x] Previews for the photo step, the moment page with "Add a voice" and with the chip (uploading, failed, ready), both sheets, Edit moment with a voice.
- [x] Commits by layer: `feat(android): record a voice in Capture`, `feat(android): record, replace or remove a voice in Edit moment`.

### Task 6: The moment page and the Path

**Files:** create `features/path/voice/MomentVoiceMachine.kt`; modify `PebbleDetail{ViewModel,Screen}.kt`, `card/{BareMomentPage,PebbleCard}.kt` where iOS's order puts it, `spine/{SpineEntry,SpineCard,SpinePebble,SpineStoneDescription}.kt`, the strings.

- [x] Bare moment: the machine under the photo (under the heading without one), before the words, as iOS's `BareMomentPage`. Pebble: in the scrolling page below the card, after the note, as iOS's `HeldCardPage`. Listening only: record and redo are dead keys.
- [x] Nothing loads before the first play. Playback stops on leaving the page, on opening edit, Complete or the delete dialog, on `ON_STOP`, and when the voice's id changes; rotation does not stop it.
- [x] `VoiceMark` beside the time in `SpineEntry` and in the card's rail, only when `hasVoice`; the description ends with `path.spine.voiceA11y`'s words. The held card carries no mark.
- [x] Tests: ViewModel stop rules and fresh player on a new voice id; fetch failure then retry; description with and without voice; a voice-only moment's page and row render.
- [x] Previews: bare with voice only, with photo and voice; held card with voice; Spine row and card with the mark, Paper and Night.
- [x] Commits: `feat(android): hear a moment's voice on its page`, `feat(android): mark a voice on the Path`.

## After the last part

Whole-stack review, emulator pass (record, keep, save, replay, edit, delete) against a signed-out debug harness or a signed-in account the maintainer opens, stacked PRs, Arkaik `AC-record-a-one-minute-voice-memo` Android to `development`, build journal, lessons below.

## Lessons learned

- **A closing bottom sheet stays composed and pressable.** A `ModalBottomSheet` takes a moment to slide away, and its keys, scrim and dialogs still answer meanwhile: the record key opened the microphone with nothing on screen. Lock what a sheet holds in the one function that opens and closes it, not at each call.
- **TalkBack re-reads the focused element when its `contentDescription` changes.** A label with a running time is spoken every second, here into the recording. Keep the time out of labels while something moves. What must be said once goes in a live region that is already there and changes, not one that appears.
- **TalkBack asks for audio focus to speak, with ducking.** Pausing on a duck pauses the voice whose key was just pressed. Android never ducks `CONTENT_TYPE_SPEECH` by itself: it calls the focus listener, so letting the callback pass is a choice the app makes.
- **`Modifier.offset` and text mirror in a right-to-left language, a `Canvas` does not.** An object drawn with both comes apart. Pin the layout direction inside it and leave the caller's modifier outside.
- **One press must be one attempt.** "Load, then play" as two calls tries twice when the load fails before it returns, which `Dispatchers.Main.immediate` allows and a queued test dispatcher hides. Make it one call, and test it on an unconfined dispatcher.
- **Nav 3 stops a popped entry's lifecycle before the page has slid away.** `ON_STOP` in the entry is therefore enough to silence a page on system back; disposal comes only after the animation. A rotation fires the same event, so check `isChangingConfigurations`.
- **The emulator can hang when it opens the Mac's microphone.** Run it with `-audio none`: the guest gets silence in real time, which proves the recorder, the encoder and the states, but not that a voice is heard. That still needs a phone.
- **A Compose BOM bump does not come alone.** Lint's version checks read the network, so the gate was red until Gradle, core-ktx and the screenshot validation API had moved too. Give the bumps their own part, first in the stack.
