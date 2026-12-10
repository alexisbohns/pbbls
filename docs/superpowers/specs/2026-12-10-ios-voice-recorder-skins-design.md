# iOS voice recorder skins — design

**Date:** 2026-12-10 · **Surface:** iOS first (Android and web mirror later) · **Builds on:** `2026-12-08-voice-notes-design.md` (stack #1731 → #1734)

## Intent

A moment can hold one voice recording of 1 to 60 seconds, a private keepsake. The first build works but its recorder sheet and player row are plain defaults that were never designed. The maintainer wants the voice to be **a realistic, tactile machine you want to press**: the same object while recording and while listening.

Why this shape: flat and line-drawn cassettes were rejected as "cheap" and as decoration. What the maintainer judges first is **affordance**: at a glance, a stranger must know this is a thing to operate, and where to press. Objects with body, material and depth passed that test; drawings did not.

Twenty-five working prototypes were built and ten were kept (`apps/ios/build/voice-exploration/recorders/picks/index.html`, git-ignored, this worktree). The maintainer may later let people **choose their recorder**, so the ten must be buildable "as skins, intelligently, without making the app monstrously heavier".

## Goals

- Replace the look of `VoiceRecorderSheet` and `VoicePlayerRow` with one skinned machine, used for both recording and listening.
- Ship **one skin, the default: the magnéto (a1)** — two reels behind smoked glass, a time display, four keys.
- Build it on a **skin contract** so the nine other kept machines can be added one by one, each as drawing code only.
- Keep everything the voice stack already guarantees (60 s cap, 1 s floor, interruption handling, upload, delete guard).
- Two deliberate behaviour changes, both consequences of the machine having play and redo keys: a **review step** in the recorder sheet, and **no drag-to-seek** (see "Behaviour changes").

## Non-goals

- No skin picker, no stored preference, no database change in this project. They arrive with the second skin.
- No Android or web work here; the contract is written so they can mirror it.
- No change to capture entry points, the Path mark, the save contract or the privacy declarations (no new data, no new purpose).
- The two disc cutters (a4, b5) are parked outside the repo for a future music feature (`~/code/pbbls-spike-disc-cutter-2026-12/`).

## Anti-goals

- A skin that carries logic. If a skin can make a recording run past 60 s, lose a take, or disagree with another skin about what "stop" does, the design failed.
- A machine that looks drawn rather than made, or whose keys do not read as keys.
- Bitmap assets per skin. Ten skins must cost code, not megabytes.
- Controls under 44 pt, or a machine that VoiceOver users cannot operate as well as today's row.

## Approaches considered

1. **One engine, skins as pure views (chosen).** The existing `VoiceRecorder` and `VoicePlayer` stay the only owners of state. A small adapter turns them into one read-only snapshot and four actions; a skin is a SwiftUI view of that snapshot. Cost: a contract to design once. Gain: a skin is a few hundred lines of drawing, cannot break recording, and is trivially previewable and snapshot-testable in every state.
2. **Each machine as its own component with its own state handling.** Fastest for one machine, but ten machines means ten copies of the state rules, and the first divergence is a bug in someone's keepsake. Rejected.
3. **Port the HTML prototypes in a web view.** Reuses the prototypes as they are, but brings a web view into the capture flow, loses Dynamic Type, VoiceOver and haptics, and cannot be mirrored natively on Android. Rejected.

## The skin contract

A skin receives a value and sends intents. Nothing else.

```swift
struct VoiceMachineSnapshot: Equatable {
    enum Phase { case empty, recording, recorded, playing, paused, finished, loading, unavailable, denied, uploading, uploadFailed }
    var phase: Phase
    var elapsed: TimeInterval      // into the take (recording) or into playback
    var duration: TimeInterval     // length of the take; 0 while empty
    var remaining: TimeInterval    // to the 60 s cap while recording, else to the end
    var level: Double              // 0…1, live loudness while recording or playing, else 0
    var canRecord, canPlay, canStop, canRedo: Bool
    var date: Date?                // the moment's date, for a label
}

enum VoiceMachineIntent { case record, stop, play, pause, redo, retryUpload }   // no remove, no seek: see below

protocol VoiceMachineSkin: View {
    init(snapshot: VoiceMachineSnapshot, reduceMotion: Bool, send: @escaping (VoiceMachineIntent) -> Void)
    static var id: String { get }            // stable slug, e.g. "magneto"
    static var size: CGSize { get }          // natural size in points
}
```

- **Derived, not stored:** tape on each reel, needle angle, lit ticks — each skin computes its picture from `elapsed`, `duration`, `remaining` and `level`. Sixty seconds is a full supply reel; a short take is a thin one.
- **`level` is new.** Today neither capture nor playback meters loudness. `SystemVoiceCapture` and `SystemVoicePlayback` gain metering (AVFoundation's built-in meters), exposed through `VoiceCapturing` / `VoicePlaybackEngine` and smoothed in the adapter. The magnéto does not need it, but the contract carries it now so later skins (needle, grille, paper trace) do not reopen the engine.
- **A stored waveform is out of scope.** Skins that draw the whole take (the paper tape c4, the screen b1) will need peaks; when the first of them is built, peaks are computed on the device from the file and cached, with no database change.
- **Motion** is driven by a single display-linked clock in the host, not by timers inside skins. With Reduce Motion, reels do not spin; amounts and digits still update.
- **Accessibility is the host's job, not the skin's.** The host exposes one element per available action with fixed French/English labels and the remaining or elapsed time as value, the same for every skin. A skin marks its drawn keys as hit areas for those actions and is otherwise hidden from VoiceOver.
- **Haptics and key sounds** come from the host on each accepted intent, so every skin feels the same under the finger.

## Behaviour changes (my calls, to confirm)

1. **A review step in the recorder sheet.** Today the sheet hands the take over and closes the instant recording stops ("there is no keep/redo step here"). With a machine that has play and redo keys, that would make half its keys dead. So: when recording stops (by the key, at 60 s, or on an interruption that kept a valid take), the sheet stays open in phase `recorded`; the person can play it, redo it, or press **Garder**, which is the only thing that hands the take to the form (`onDone`) and closes the sheet. Cancel discards the take. `VoiceRecorderSheetLogic` and its tests change accordingly; `VoiceRecorder` itself does not (its `.finished(RecordedVoice)` is the review state, and the sheet owns a local `VoicePlayer` loaded from the take's file). The swipe-to-dismiss lock extends to the review step while a take is unsaved, with the existing discard confirmation.
2. **No drag-to-seek.** `VoicePlayerRow` supports tap and drag seeking and an adjustable VoiceOver action. The machines have no scrubber and the clip is at most 60 s: the contract drops seeking. VoiceOver keeps play, pause and "replay from the start".

## Where state comes from

The adapter (one `@Observable` object per presented machine) has three inputs, not two: the `VoiceRecorder`, a `VoicePlayer`, and the voice's upload state from its owner (`AttachedVoice.UploadState` through `VoiceUploadCoordinator`). Phase mapping, first match wins:

| Source | Phase |
|---|---|
| recorder `.denied` | `denied` (the existing microphone message, shown by the host under the machine) |
| recorder `.failed` | `unavailable` (existing failure message; record key stays available to try again) |
| recorder `.recording` | `recording` |
| upload failed / uploading (only once a take is kept) | `uploadFailed` / `uploading` |
| player `.loading` / `.unavailable` | `loading` / `unavailable` |
| player `.playing` / `.paused` | `playing` / `paused` |
| player `.ready` after it has played to the end (the adapter remembers `onFinish` until the next play or redo) | `finished` |
| a take or a saved voice exists | `recorded` |
| otherwise | `empty` |

`elapsed` while recording: the recorder stays the authority and keeps publishing whole seconds from its injected clock (tests unchanged); for smooth reels the adapter interpolates between ticks with the host's display clock and never runs ahead of the next tick.

**Remove and confirmations are host chrome, not skin keys.** "Retirer la voix" (with its existing confirmation) sits in the listening sheet's chrome, only where a voice can be removed (edit and record forms, never the read-only moment page). The `redo` intent is confirmed by the host exactly when it would replace a kept or saved voice (the existing "current voice will be replaced" copy); redoing an unkept take in the review step needs no confirmation.

## Where the machine appears

- **Recording** (`CaptureFlowView`, `EditMomentSheet`): the recorder sheet shows the machine at its natural size (magnéto: 340 × 226 pt), with Cancel in the sheet chrome and "Garder" below once a take exists. The sheet still cannot be swiped away while recording.
- **Listening on the moment page** (the held card, via `VoicePlayback`): **my call, to confirm** — the page shows a small unskinned voice chip under the card (date and length, one tap), and the tap opens the same machine in a sheet, ready to play. Reason: at 226 pt tall the magnéto does not fit under the card on small phones, and shrinking it would put its keys under 44 pt. One drawing per skin, always full size, always pressable. The chip replaces `MomentVoiceRow`'s player on `HeldCardPage` and `BareMomentPage`; the audio still loads on demand (on the first play, as today), and closing the sheet stops playback, as leaving the page does today.
- **Edit and record forms** (`EditMomentSheet`, `RecordMomentStep`): the same chip, opening the same sheet, for a pending voice (local file) as for a saved one; this is where Remove lives, and Redo reopens the recorder sheet.

## The magnéto (default skin)

Source of truth for the look: object `a1` in the picks page. Cream moulded body, smoked-glass window with two three-spoke reels and a visible tape path, a dark display reading the time left (recording) or elapsed / total (listening), and a 2 × 2 key block: record (berry `primary`), stop, play, redo. Keys latch down while active. Near the cap (last 5 s) the display turns to the app's orange `error` role; no red anywhere.

Built with SwiftUI shapes, gradients and shadows only. Colours come from `Color.pebbles` roles where a role exists; the machine's own materials (cream plastic, smoked glass, reel metal) are a small named palette local to the skin, in a light and a night variant, declared the way `ThemeLiteralsTests` allows for a deliberate exception (read the test first; if it has no such mechanism, the skin's palette goes through the colour generator instead of an allowlist of hex literals).

The working prototype of `a1`, self-contained (open it in a browser; ×10 and Nuit toggles), is kept at `docs/superpowers/specs/assets/2026-12-10-voice-machine-magneto.html`: the look's reference once the git-ignored exploration folder is gone.

## Constraints

- iOS 17, SwiftUI, `@Observable`, Swift Testing. No new dependency.
- Strings in `Localizable.xcstrings`, en and fr.
- `VoiceRecorder` / `VoicePlayer` public behaviour and their tests stay as they are; only metering is added. `VoiceRecorderSheetLogic` and `VoiceSeekLogic` do change (review step; seeking removed).
- The existing post-save ordering (`purgeDetached` → `markSaved` → `player.stop()` → `discardLocalFiles()`) is untouched.
- Data safety: no change.

## Left to the builder

- File layout under `Features/PebbleMedia/Voice/Machine/` and the adapter's name.
- How the snapshot is assembled from the two engines, and the smoothing of `level`.
- The exact SwiftUI construction of the magnéto, as long as it matches a1 side by side in every phase, light and night.
- The test list: the adapter's phase mapping (every engine state pair → one phase), intent gating, reel amounts at 0 / 8 / 42 / 60 s, and reference renders of the magnéto per phase.
- Whether `VoiceRecorderSheet` and `VoicePlayerRow` are rewritten in place or replaced.

## Later, each its own small project

- Second skin + picker in Settings + a stored preference (a column on the profile, synced across devices) + the Android and web mirrors of the contract.
- The remaining kept machines: a2 galet, a5 vumètre, b1 boîte à voix, c1 platine de poche, c4 ruban de papier, c5 capsule micro, d3 cadran de pierre, e3 poste à cadran, e4 lame d'aluminium.
