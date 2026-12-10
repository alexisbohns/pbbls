# iOS Voice Recorder Skins Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the plain voice recorder sheet and player row on iOS with one skinned, tactile machine (default skin: the magnéto) built on a skin contract that later machines plug into as drawing code only.

**Architecture:** `VoiceRecorder` and `VoicePlayer` stay the only owners of state. A `VoiceMachineModel` adapter turns them, plus the voice's upload state, into a read-only `VoiceMachineSnapshot` and routes six intents back. A `VoiceMachineHost` view owns the display clock, accessibility and haptics, and draws one `VoiceMachineSkin`. The recorder sheet gains a review step; listening happens in a sheet opened from a small chip.

**Tech Stack:** Swift 5.10, SwiftUI (iOS 17), Observation, AVFoundation metering, Swift Testing, xcodegen. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-10-ios-voice-recorder-skins-design.md`

**Issue and branches:** one iOS issue in milestone M71 · Voice (written #1735). Three parts, stacked with `gh stack`, each lint- and test-green alone. Base of Part 1: `feat/1728-voice-declarations-ios` while the voice stack is unmerged, else `main`.

| Part | Branch | PR title |
|---|---|---|
| 1 | `feat/1735-voice-machine-contract-ios` | `feat(ios): a snapshot and intents for the voice machine` |
| 2 | `feat/1735-voice-magneto-skin-ios` | `feat(ios): the magnéto, first voice machine skin` |
| 3 | `feat/1735-voice-machine-screens-ios` | `feat(ios): record and listen on the voice machine` (Resolves #1735) |

## Global Constraints

- iOS 17 APIs only; `@Observable`, never `ObservableObject`; Swift Testing (`@Suite`, `@Test`, `#expect`), never XCTest; `os.Logger`, never `print`.
- New files live under `apps/ios/Pebbles/Features/PebbleMedia/Voice/Machine/`; tests under `apps/ios/PebblesTests/Voice/`. Run `xcodegen generate` after adding files.
- Tests run on simulator id `C698753D-B8E9-4305-83E7-816992ED8923` with `-derivedDataPath /private/tmp/claude-501/s/134268153035/scratchpad/dd-voice` (a dedicated simulator; never the shared one).
- `VoiceRecorder` and `VoicePlayer` keep their public behaviour and every existing test passes unchanged, except where a task says otherwise.
- Cap 60 s, floor 1 s (`VoiceLimits`). The post-save ordering `purgeDetached` → `markSaved` → `player.stop()` → `discardLocalFiles()` is untouched.
- A skin holds no state machine: it reads a `VoiceMachineSnapshot` and calls `send`. No timers, no `Task`, no AVFoundation inside a skin.
- No bitmap assets. Shapes, gradients, shadows only.
- Colours: `Color.pebbles.<role>` where a role exists. A skin's own materials live in one palette file per skin, light and night, with an exact-count entry in `ThemeLiteralsTests.allowlist` and a reason. No pure red; the last-5-seconds warning uses `Color.pebbles.error` (orange).
- Every drawn key is at least 44 × 44 pt at the skin's natural size. The host scales a skin down to the available width, never up, and never below 0.9 (below that the sheet scrolls horizontally instead).
- User-facing strings go in `Localizable.xcstrings` with `en` and `fr`; no entry left `New` or `Stale`. Search the catalog for an existing key before adding one.
- Reference images are a CI-only gate on this Mac: do not judge them locally, do not add the `rebaseline-ios-screenshots` label yourself.
- PR bodies: `Data safety: no change`; no `## Lab Note`; no Kritik finding ids.

## Review Focus

1. **An interruption while recording** (call, app backgrounded) that kept a valid take must land in the review step with the take playable, not close the sheet or lose it. Test in Task 7.
2. **Redo or Cancel while the review player is playing** must stop playback before discarding the file. Test in Task 7.
3. **A take that ends exactly at 60 s** by the cap must reach `recorded` with `duration == 60` and both reels' amounts consistent (supply empty). Tests in Tasks 3 and 5.
4. **Phase precedence when a kept voice's upload fails while it is playing**: playback state wins while playing or paused; the failure shows once playback stops. Test in Task 2.
5. **Narrow width** (320 pt, Display Zoom): the magnéto scales to 0.9 at most and stays operable; nothing clips. Reference render in Task 6.

---

## Part 1 — the contract

### Task 1: Loudness metering in the two audio seams

**Files:**
- Create: `Machine/VoiceLevel.swift`; Test: `PebblesTests/Voice/VoiceLevelTests.swift`
- Modify: `VoiceRecorder.swift` (protocol `VoiceCapturing`, class `VoiceRecorder`), `VoicePlayer.swift` (protocol `VoicePlaybackEngine`, class `VoicePlayer`), `SystemVoiceCapture.swift`, `SystemVoicePlayback.swift`, and the fakes in `VoiceRecorderTests.swift` / `VoicePlayerTests.swift`.

**Interfaces — produces:**
- `enum VoiceLevel { static func normalized(decibels: Float) -> Double }` — maps −50 dB…0 dB linearly to 0…1, clamped.
- `VoiceCapturing.level: Double { get }` and `VoicePlaybackEngine.level: Double { get }` (0…1, instantaneous).
- `VoiceRecorder.currentLevel() -> Double` (the capture's level while `.recording`, else 0) and `VoicePlayer.currentLevel() -> Double` (the engine's level while `.playing`, else 0). Plain methods, not observed properties: the host polls them each frame.
- `VoicePlayer.finishCount: Int` (`private(set)`, observed), incremented each time playback reaches the end by itself.

- [ ] **Step 1: failing tests** in `VoiceLevelTests`:

```swift
#expect(VoiceLevel.normalized(decibels: -160) == 0)
#expect(VoiceLevel.normalized(decibels: -50) == 0)
#expect(VoiceLevel.normalized(decibels: -25) == 0.5)
#expect(VoiceLevel.normalized(decibels: 0) == 1)
#expect(VoiceLevel.normalized(decibels: 3) == 1)
```

and, in the existing suites: recorder `currentLevel()` is 0 when idle and equals the fake capture's `level` (0.7) while recording; player `currentLevel()` is 0 when ready and 0.4 while playing; `finishCount` goes 0 → 1 when the fake engine fires `onFinish`, and stays 1 after `stop()`.
- [ ] **Step 2:** run the three suites, expect failures on the missing members.
- [ ] **Step 3:** implement. Real seams: `isMeteringEnabled = true`, then `updateMeters()` + `averagePower(forChannel: 0)` inside the `level` getter.
- [ ] **Step 4:** run `PebblesTests/Voice`, expect all green (existing tests untouched apart from the fakes gaining `level`).
- [ ] **Step 5:** commit `feat(ios): meter the voice while recording and playing`.

### Task 2: Snapshot, intents and the phase rules

**Files:** Create `Machine/VoiceMachineSnapshot.swift`, `Machine/VoiceMachinePhaseLogic.swift`; Test `PebblesTests/Voice/VoiceMachinePhaseLogicTests.swift`.

**Interfaces — produces** (exactly as in the spec's contract section, plus):

```swift
enum VoiceMachinePhaseLogic {
    static func phase(recorder: VoiceRecorder.State, player: VoicePlayer.State,
                      upload: AttachedVoice.UploadState?, hasVoice: Bool, playedToEnd: Bool) -> VoiceMachineSnapshot.Phase
    static func allowed(_ phase: VoiceMachineSnapshot.Phase) -> Set<VoiceMachineIntent>
}
```

`VoiceMachineIntent` is `Hashable`. `allowed`: empty → record; recording → stop; recorded/finished → play, redo; playing → pause, stop, redo; paused → play, stop, redo; uploading → play, redo; uploadFailed → retryUpload, play, redo; unavailable → record, redo (the model then drops whichever of the two its context cannot do); loading, denied → none.

- [ ] **Step 1: failing tests**, one `@Test(arguments:)` table covering every row of the spec's "Where state comes from" table, plus: playing + upload failed → `.playing`; ready + upload failed → `.uploadFailed`; ready + `playedToEnd` + `hasVoice` → `.finished`; recorder `.finished` + player `.idle` → `.recorded`; everything idle, no voice → `.empty`. And `allowed` for each of the eleven phases.
- [ ] **Step 2:** run, expect failure. **Step 3:** implement both functions as pure `switch`es. **Step 4:** run, expect pass.
- [ ] **Step 5:** commit `feat(ios): one phase for the voice machine`.

### Task 3: The adapter

**Files:** Create `Machine/VoiceMachineModel.swift`, `Machine/VoiceLevelSmoother.swift`; Test `PebblesTests/Voice/VoiceMachineModelTests.swift`.

**Interfaces — consumes:** Tasks 1–2. **Produces:**

```swift
struct VoiceLevelSmoother { mutating func step(toward target: Double) -> Double }   // attack 0.5, release 0.15 per frame

@MainActor @Observable final class VoiceMachineModel {
    struct Source {
        var upload: () -> AttachedVoice.UploadState?
        var keptDurationMs: () -> Int?        // a kept or saved voice's length; nil when none
        var date: Date?
        var allowsRedo: Bool                  // false on the read-only moment page
    }
    init(recorder: VoiceRecorder?, player: VoicePlayer, source: Source,
         onRedo: @escaping () -> Void, onRetryUpload: @escaping () -> Void, onFirstPlay: @escaping () -> Void)
    func snapshot(now: ContinuousClock.Instant) -> VoiceMachineSnapshot
    func send(_ intent: VoiceMachineIntent)
}
```

Rules: `recorder` is nil in listening-only contexts. `send` drops any intent not in `allowed(phase)`, `.record` when `recorder` is nil, and `.redo` when `allowsRedo` is false; the snapshot's `canRecord` / `canPlay` / `canStop` / `canRedo` say the same thing. `level` is a `VoiceLevelSmoother` stepped once per `snapshot(now:)` call toward the recorder's or the player's `currentLevel()`. `.record` → `Task { await recorder.start() }`; `.stop` → recorder stop while recording, else `player.stop()`; `.play` → `onFirstPlay()` when the player is `.idle`, else `player.toggle()`; `.pause` → `player.toggle()`; `.redo` → `player.stop()` then `onRedo()`; `.retryUpload` → `onRetryUpload()`. `playedToEnd` is true from a `finishCount` increase until the next play or redo. While recording, `elapsed = 60 − remainingSeconds` plus the time since the last whole-second change, capped just under the next second; `remaining = 60 − elapsed`; `duration = elapsed`. While listening, `duration` is the kept length, `elapsed = progress × duration`, `remaining = duration − elapsed`.

- [ ] **Step 1: failing tests** with the existing fakes and a manual `ContinuousClock.Instant` sequence: recording at tick 20 then +0.4 s → `elapsed ≈ 20.4`, +1.7 s without a tick → `elapsed < 21`; cap reached → phase `.recorded`, `duration == 60`, `remaining == 0`; play to the end → `.finished`, then `.play` → `.playing` and `playedToEnd` cleared; `.record` while `.recording` is dropped (fake capture's begin count stays 1); `.redo` while playing calls the fake engine's `stop()` before `onRedo`; smoother rises faster than it falls (two steps toward 1 from 0 give 0.5 then 0.75; two steps toward 0 from 1 give 0.85 then 0.7225).
- [ ] **Step 2–4:** run red, implement, run green. **Step 5:** commit `feat(ios): the voice machine reads two engines as one`.
- [ ] **Step 6:** `npm run lint --workspace=@pbbls/ios`, full `PebblesTests/Voice`, push, open draft PR 1.

---

## Part 2 — the magnéto

### Task 4: Keep the prototype with the spec

**Files:** Create `docs/superpowers/specs/assets/2026-12-10-voice-machine-magneto.html`.

- [ ] **Step 1:** copy `~/code/pbbls-spike-disc-cutter-2026-12/a4.html`'s approach: a self-contained page holding only object `a1` from `apps/ios/build/voice-exploration/recorders/a/index.html` (its CSS, markup, engine, ×10 and night toggles). It is the look's source of truth; the build folder is git-ignored and will not survive the worktree.
- [ ] **Step 2:** open it, record and play once at ×10. **Step 3:** add one line to the spec's magnéto section pointing at the file. Commit `docs(ios): the magnéto prototype, kept with its spec`.

### Task 5: Tape geometry

**Files:** Create `Machine/Magneto/MagnetoTape.swift`; Test `PebblesTests/Voice/MagnetoTapeTests.swift`.

**Produces:**

```swift
enum MagnetoTape {
    static let hubRadius: CGFloat = 15, fullRadius: CGFloat = 40
    static func packRadius(seconds: TimeInterval) -> CGFloat          // area grows linearly with seconds; 60 s = fullRadius
    static func reels(_ s: VoiceMachineSnapshot) -> (supply: CGFloat, takeUp: CGFloat)
    static func angle(_ s: VoiceMachineSnapshot, reduceMotion: Bool) -> Angle   // 120°/s of elapsed while recording or playing; 0 with reduceMotion
}
```

While recording: supply holds `60 − elapsed`, take-up holds `elapsed`. In every other phase with a voice: supply holds `duration − elapsed`, take-up holds `elapsed`. Empty: supply holds 60, take-up 0.

- [ ] **Step 1: failing tests:** `packRadius(0) == 15`, `packRadius(60) == 40`, `packRadius(15)` is `sqrt(15² + (40² − 15²)/4)` within 0.01; recording at 20 s → supply `packRadius(40)`, take-up `packRadius(20)`; recorded 42 s, elapsed 0 → supply `packRadius(42)`, take-up 15; finished 60 s take at elapsed 60 → supply 15, take-up 40; angle with `reduceMotion` is `.zero`.
- [ ] **Step 2–4:** red, implement, green. **Step 5:** commit `feat(ios): how much tape is on each reel`.

### Task 6: The skin, its host and its renders

**Files:**
- Create: `Machine/VoiceMachineSkin.swift` (protocol + `VoiceMachineSkins.default`), `Machine/VoiceMachineHost.swift`, `Machine/Magneto/MagnetoPalette.swift`, `Machine/Magneto/MagnetoSkin.swift`, `Machine/Magneto/MagnetoKey.swift`, `PebblesTests/References/VoiceMachineReferences.swift`, and a Debug entry "Voice machine" beside the Stone lab (find it with `grep -rn "Stone lab" apps/ios/Pebbles`).
- Modify: `PebblesTests/ThemeLiteralsTests.swift` (allowlist entry for `MagnetoPalette.swift`), `Localizable.xcstrings`.

**Interfaces — produces:**

```swift
protocol VoiceMachineSkin: View {
    init(snapshot: VoiceMachineSnapshot, reduceMotion: Bool, send: @escaping (VoiceMachineIntent) -> Void)
    static var id: String { get }
    static var size: CGSize { get }
}
struct VoiceMachineHost: View { init(model: VoiceMachineModel) }
struct MagnetoSkin: VoiceMachineSkin { static let id = "magneto"; static let size = CGSize(width: 340, height: 226) }
```

- The host draws the default skin inside `TimelineView(.animation)` (paused when the phase is not recording or playing), passes `model.snapshot(now:)`, scales to fit per the global rule, plays the existing haptic on each accepted intent, and exposes VoiceOver elements for `allowed(phase)` only, with the labels below and the time as value; the skin itself is `accessibilityHidden`.
- The magnéto matches the kept prototype (Task 4) side by side: body 340 × 226, corner 34; smoked window 196 × 150 at (14, 14), corner 20, two 88 pt three-spoke reels with the tape pack under them sized by `MagnetoTape`, tape path to a head at the window's foot; three grille bars under the window; right column 104 wide at x 222: a 54 pt display (time left while recording, `elapsed / duration` otherwise, a small caps caption, a lamp lit while recording) over a 2 × 2 key block (record in `primary`, stop, play, redo). A key latches down while its action is live; disabled keys are dimmed and do not move. In the last 5 s of recording the display digits take `Color.pebbles.error`.
- Strings (check the catalog first): Record / Enregistrer, Stop / Arrêter, Play / Écouter, Pause / Pause, Record again / Refaire, Retry upload / Réessayer l'envoi, LEFT / RESTE, "%@ left" / « %@ restantes » for the VoiceOver value.

- [ ] **Step 1:** write `VoiceMachineReferences` first: the magnéto in empty, recording 20 s, recording 56 s, recorded 42 s, playing 21 / 42, paused, finished, uploading, uploadFailed, denied; paper and night; `fr`; plus recording 20 s at 320 pt wide. Build each from a literal `VoiceMachineSnapshot` (no engines).
- [ ] **Step 2:** build the palette, key style and skin; add the allowlist entry with the exact count and the reason "the magnéto's own materials, light and night".
- [ ] **Step 3:** render the references to PNG on this Mac and compare each **side by side with the prototype in the same phase** (open the Task 4 page, set ×10, reach the phase). Fix until proportions, materials and key states match. At least three look-and-fix passes; note what still differs in the PR body.
- [ ] **Step 4:** build the Debug lab screen: the host on a fake model with a phase picker and a time slider.
- [ ] **Step 5:** `ThemeLiteralsTests`, `LocalizationTests`, lint, build. Commit `feat(ios): the magnéto`. Push, draft PR 2 (reference images are new: say so in the body).

---

## Part 3 — the screens

### Task 7: A review step in the recorder sheet

**Files:** Modify `VoiceRecorderSheet.swift`, `VoiceInteractionLogic.swift` (`VoiceRecorderSheetLogic`), `PebblesTests/Voice/VoiceInteractionLogicTests.swift`, `PebblesTests/References/VoiceReferences.swift`; `Localizable.xcstrings`.

**Interfaces — produces:**

```swift
extension VoiceRecorderSheetLogic {
    static func blocksSwipeDismiss(state: VoiceRecorder.State) -> Bool   // now true for .recording AND .finished
    static func canKeep(state: VoiceRecorder.State) -> Bool              // true only for .finished
    static func needsDiscardConfirmation(state: VoiceRecorder.State) -> Bool   // true only for .finished
}
```

`VoiceRecorderSheet(onDone:onCancel:)` keeps its signature. It no longer calls `onDone` when the state becomes `.finished`. It owns a `VoicePlayer` and a `VoiceMachineModel(recorder:player:…)`; when a take exists it loads the player from `RecordedVoice.fileURL`. Chrome: Cancel (top), and under the machine a primary "Garder" / "Keep" button enabled by `canKeep`, which calls `onDone(recorded)` once and dismisses. The machine's redo runs `player.stop()`, `recorder.discard()` and returns to `.empty` with no confirmation. Cancel with a take asks "Discard this recording?" / « Abandonner cet enregistrement ? » then `player.stop()`, `recorder.discard()`, `onCancel()`. The denied and failed messages and the Settings button stay, shown under the machine.

- [ ] **Step 1: failing tests:** the three logic functions for all five recorder states; and, with fakes, a sheet-level model test: interruption after 3 s → phase `.recorded`, take present; `.redo` while playing → engine stopped, recorder `.idle`, the temp file removed.
- [ ] **Step 2–4:** red, implement, green. Update `VoiceReferences` to the new sheet states (ready, recording, review, denied).
- [ ] **Step 5:** commit `feat(ios): listen before you keep a recording`.

### Task 8: The chip and the listening sheet

**Files:** Create `Machine/VoiceChip.swift`, `Machine/VoiceListeningSheet.swift`; Modify `VoicePlayback.swift` (`MomentVoiceRow`), `Features/Record/Steps/RecordMomentStep.swift` (~line 218), `Features/Path/EditMomentSheet.swift` (~line 248), `Features/Capture/CaptureFlowView.swift` where the pending voice is shown; `Localizable.xcstrings`; tests in `PebblesTests/Voice/VoicePlaybackTests.swift`, references in `VoiceReferences.swift`.

**Interfaces — produces:**

```swift
struct VoiceChip: View { init(durationMs: Int, date: Date?, upload: AttachedVoice.UploadState?, action: @escaping () -> Void) }
struct VoiceListeningSheet: View {
    init(voice: FormVoice, player: VoicePlayer, date: Date?, onFirstPlay: @escaping () -> Void,
         onRedo: (() -> Void)? = nil, onRemove: (() -> Void)? = nil, onRetry: (() -> Void)? = nil)
}
```

The chip is unskinned: a tonal capsule, the set's voice glyph, the length (`VoiceTimeFormat`) and, when uploading or failed, the existing status wording; one tap opens the sheet. The sheet shows `VoiceMachineHost` on a listening-only model (`recorder: nil`), a Done button, and — only when the closures are given — "Retirer la voix" with the existing remove confirmation in the chrome. The machine's redo asks the existing "current voice will be replaced" confirmation, then calls `onRedo` (callers dismiss this sheet and present the recorder sheet). Dismissing the sheet calls `player.stop()`. The same `onFirstPlay` loading path as today is used by all three callers; on the moment page neither `onRedo` nor `onRemove` is passed, so the redo key is disabled there (pass `allowsRedo: false` through the model's source).

- [ ] **Step 1: failing tests:** dismissing the sheet stops the player (existing `VoicePlaybackTests` style); a listening-only model never allows `.record`; redo is not allowed when `allowsRedo` is false.
- [ ] **Step 2–4:** red, implement at the four call sites, green. References: chip (saved, uploading, failed; paper and night), listening sheet (recorded, playing).
- [ ] **Step 5:** commit `feat(ios): a voice opens its machine`.

### Task 9: Remove what the machine replaced

**Files:** Delete `VoicePlayerRow.swift`, `VoiceSeekLogic` (in `VoiceInteractionLogic.swift`) and their tests and references; prune strings now unused from `Localizable.xcstrings`.

- [ ] **Step 1:** `grep -rn "VoicePlayerRow\|VoiceSeekLogic\|VoicePlayerRowContent" apps/ios` returns nothing after the deletion.
- [ ] **Step 2:** `xcodegen generate`, full build, the whole `PebblesTests/Voice` folder, `ThemeLiteralsTests`, `LocalizationTests`, `npm run lint --workspace=@pbbls/ios`. All green (reference suites judged on CI only).
- [ ] **Step 3:** commit `chore(ios): the player row gives way to the machine`. Push, draft PR 3 with `Resolves #1735`, `Data safety: no change`, the list of new and removed reference images, and the device checklist below. Move the iOS voice views to `development` on the Arkaik map with the `arkaik-mcp` tools (stop and say so if they are unavailable).

### Task 10: Device pass (maintainer and controller, not a subagent)

- [ ] On the iPhone 15: record 5 s, review, redo, record to the 60 s auto-stop, play, Keep, save; reopen the moment, tap the chip, play to the end, replay; silent switch on; a call during recording lands in review; Cancel with a take asks first; edit a moment: Remove and Redo each ask; night theme; VoiceOver can do all of it; Reduce Motion stops the reels.
- [ ] Compare the phone side by side with the Task 4 prototype in each phase, not with memory.
- [ ] Only then: the maintainer looks at the CI renders and adds `rebaseline-ios-screenshots`, one PR at a time.
