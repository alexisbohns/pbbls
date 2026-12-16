# Voice notes on Android — design

Issue #1729 · milestone M71 · Voice. Approved by the maintainer on 2026-12-17 ("Oui, le magnéto").

## Intent

Some moments are easier to say than to write. iPhone users can already leave a one-minute voice on a moment; Android users cannot, and a moment recorded on an iPhone shows nothing of its voice on their phone. Android gets the same voice notes, with the same machine, done the Android way.

The shared design is `2026-12-08-voice-notes-design.md` (contract, privacy, limits). The machine is `2026-12-10-ios-voice-recorder-skins-design.md`. This document holds only what is specific to Android.

## Goals

- Record one voice of at most 60 s on a moment, from Capture and from Edit moment; replay, redo, remove.
- Hear a moment's voice on its opened page. Know from the Path that a moment has one.
- The magnéto, redrawn in Compose, matching the iOS references side by side in light and night.
- A voice-only moment can be opened, edited and deleted without losing or leaking its recording.

## Non-goals

The iOS card models (cassette, telegram, tag), a second skin, a transcript, sharing a voice, voice on the quick moment, background recording, the web.

## Anti-goals

- A recording lost because a call came, the phone rotated, or the app went to the background.
- A microphone left open, a foreground service, or a recording the person did not start.
- A saved moment pointing at a file that was deleted, or a file left in Storage that nothing points at.
- A new dependency, an animation running while the machine is at rest.

## Constraints

- The server contract is live and is not changed here.
- The path is `{user_id}/{voice_id}/voice.m4a`, lowercase; `audio/mp4`; at most 1 048 576 bytes; 1 000–60 000 ms.
- Every Android merge to `main` ships to Play internal testing. **The Data safety CSV (audio already declared) is imported in Play Console before the part that asks for the microphone merges.**
- en and fr strings. No red: errors use the theme's `error` (orange).

## Approaches

- **A. The magnéto in Compose, over a small engine on the platform's `MediaRecorder` and `MediaPlayer`.** Same object on both phones, no dependency, no asset. Costs drawing about a thousand lines of SwiftUI again. **Picked by the maintainer.**
- **B. A plain Material 3 recorder first, the magnéto later.** Faster, but the two phones differ and the screen is built twice. Rejected.
- **C. Media3 for playback.** Rejected here: one short local file does not need it, and it adds size for nothing.

## What the maintainer decided

Look A; the entries (« Voix » beside the photo choices in Capture, « Ajouter une voix » on the moment page and in Edit moment); recording in a sheet that stops itself at 60 s then offers listen, redo, keep; a call or leaving the app stops the take and keeps it; the machine directly on the opened moment page; a small mark on the Path; the six-step delivery, Compose bump first.

## My calls

1. **Where things live.** Engines, repository and coordinator in `core/data/voice`; the machine and its sheets in `features/path/voice`, as every host is in `features/path`; the magnéto's material colours in `core/designsystem`, where `ThemeLiteralsTest` expects colours to be decided, so no allowlist is needed.
2. **No sound level.** The magnéto never draws it on iOS either, and reading it during playback would need the microphone permission on Android.
3. **Rotation does not interrupt.** The recorder lives in the ViewModel. Only a real stop of the app (`ON_STOP` that is not a configuration change), a lost audio focus or a microphone failure ends the take; each keeps what was said when it lasted at least a second.
4. **The screen stays on while recording**, so the one-minute take does not end on a screen timeout.
5. **Exclusive transient audio focus while recording** silences notifications; transient focus while listening pauses music and gives it back.
6. **The permission is asked when the sheet opens to record, never before**, with the system dialog alone. Refused: the message and a button to the app's own settings page. Coming back with the permission granted lets the record key work at once.
7. **A draft survives process death** once its voice is uploaded: id and duration go in `SavedStateHandle`, like the photo. A take not yet kept is not saved.
8. **The coordinator locks during a save**, like the Android photo coordinator, on top of iOS's ordering (delete the replaced file only after the save).
9. **Two present defects are fixed with the data part:** a voice-only moment cannot be saved from Edit moment, and deleting a moment leaves its voice file in Storage.
10. The "needs a name or a photo" messages name the voice too.
11. Material sheets, dialogs and buttons around the machine; the machine itself is the only object that is not Material. One TalkBack element per key, each at least 48 dp to press.

## Left to the builder

The exact Compose construction of the machine, as long as it matches the iOS references in every phase; private helpers; the split of previews.
