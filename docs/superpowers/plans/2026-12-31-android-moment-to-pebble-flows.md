# From Moment to Pebble, Android — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring the creation flows of the spec (decisions F1 to F28) to `apps/android`, mirroring iOS (#1914), with Android's own photo picker, system back and Material 3.

**Architecture:** No database work: `save_moment`, `set_moment_audience`, `set_moment_souls`, `complete_pebble` (with `emotion_ids`), `link_soul` and `sharing_suggestions` are live. Rules are plain Kotlin with JVM tests, each one checked against the web module that already proves it; screens are stateless composables over one `@HiltViewModel` each. Seven stacked branches, one PR each. Every one leaves the app whole, because each merge ships to Play internal testing.

**Tech Stack:** Kotlin, Compose, Material 3 Expressive, Hilt, Navigation 3, supabase-kt, kotlinx.serialization, JUnit, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md`. Read it with this plan, its last section "What the web shipped" included. **The contract with iOS** is the section "Contract for Android" of `docs/superpowers/plans/2026-12-31-ios-moment-to-pebble-flows.md` (branch `docs/1914-moment-to-pebble-plan-ios`); this plan follows its points 1 to 17, written "contract N" below. Design: https://claude.ai/artifact/Vjsxo4sSyuWH2yMYjsyVJT, pages 1 to 7.

Source paths are relative to `apps/android/app/src/main/kotlin/app/pbbls/android/`, test paths to `apps/android/app/src/test/kotlin/app/pbbls/android/`. "Oracle" names the web file whose rule and test cases are ported.

## Global Constraints

- Read `apps/android/CLAUDE.md` first. `core/` never imports `features/`; a feature never imports another. Home reaches these screens by a `PebblesKey`.
- "Me" is selected at the start, always. A share is never restored: neither the faces nor the photo answer goes in `SavedStateHandle`. The draft goes as soon as the save is answered, before the share is sent: cleared later, a kill in between brings a kept moment back as a draft. The photo answer given on a moment stays when its photo is replaced; a No is never undone by the app (contract 6).
- `save_moment` then `set_moment_audience`: two calls, never folded together.
- `complete_pebble` never carries `soul_ids` or `new_souls`. People are written with `set_moment_souls`, the whole set, so an old list can erase someone noted elsewhere (contract 12): read the moment's people just before each write, apply only what was changed on this phone, and write nothing if that read fails. After a lost answer, settle what that write did from the choice made here, not from the set sent, and send again even if the sets match; neither the chooser nor the sentence opens until the moment has been read again. Only a tap, or `soul_not_owned` then a fresh list, takes someone off.
- The id of a photo and of a voice is made once and reused by every attempt. `save_moment` accepts an `id` for an **update only**: an unknown one is refused with `moment_not_found`, so the phone cannot choose a new moment's id.
- **Refusal or lost answer** (contract 4): an answer carrying a server code is a refusal; anything else is a lost answer.
- An uploaded file is deleted only on Discard or replacement, and only after a read shows no row uses it. If the read fails, the file stays. A read without a signed-in session counts as failed: the server answers "no rows", which proves nothing (contract 3 and 5). A photo or a recording is locked while its save runs.
- After a lost answer the app never says "only you can see it", and never offers to share again until the moment has been read (contract 8).
- Every button that shares names who will see the moment, the leaving question's included; one that cannot keeps for the person alone or is not offered. A label never says fewer people than the truth: a read begun before a share was sent or answered does not change it, a saved share is what it shows even if the next read fails, and after a lost answer no screen names an audience until the moment has been read again (contract 7).
- No stone, glyph or result colour in the flow before "See my pebble".
- A sentence's stem and answer are two strings, never joined in code. The list of domains uses `android.icu.text.ListFormatter`.
- Every gesture has a tap or a button that does the same. Back is `NavigationBackHandler`. Where typed text would be lost, **every** way out asks first: back gesture, back button, ✕.
- Strings in `res/values/strings.xml` and `res/values-fr/strings.xml`; French says "tu". The words are the web catalogue's, verbatim (`apps/web/lib/i18n/messages/{en,fr}.json`), except the two sentences of contract 8 below and the person's page, which takes iOS's.
- **Settled by the maintainer on 2026-12-31.** A shot or a recording is kept at once only when the moment page is empty, and attached to it otherwise (contract 2); a voice recorded on an empty page is kept on stop, with no listen step. And these words (contract 8):
  - "Your moment is kept, but we couldn't check who can see it." / « Ton moment est gardé, mais on n'a pas pu vérifier qui le voit. », with "Check again" / « Vérifier à nouveau »
  - "We couldn't check that your moment was kept. Try again: it won't be kept twice." / « On n'a pas pu vérifier que ton moment a été gardé. Réessaie : il ne sera pas gardé deux fois. »
- Errors use the scheme's orange `error` role. No server message reaches the screen. No colour, corner or font-size literal in `features/` or `core/ui` (`ThemeLiteralsTest`). New screens apply `Modifier.readableWidth()`; custom motion obeys `rememberReduceMotion()`; targets are 48 dp.
- New fields of a `PebblesKey` have a default, so a stack saved by an earlier build still decodes.
- Ids are sent lowercased and dates at whole seconds, as the payload builders already do.
- No new dependency, no new permission, nothing running at rest.

**Android gate**, run from `apps/android/` at the end of every part, with JDK 21 and `ANDROID_HOME` set and `secrets.properties` copied into the worktree:

```bash
./gradlew ktlintCheck lint testDebugUnitTest compileDebugScreenshotTestKotlin assembleDebug
```

CI adds an unsigned `bundleRelease`. Previews of a changed screen (`src/screenshotTest/`) are updated in the same part.

**Screen check**, at the end of every part with a screen: side by side with the canvas page named in the task, light and dark, French, large text, keyboard open where there is a field. On the emulator; on the maintainer's Pixel 8 only with their yes, since it holds their real account.

**Every PR:** `Part of #1915`, and `Resolves #1915` on the last one. Labels `feat` (`fix` for Part 2), `ui`, `android`; milestone M70 · Record flow. `Data safety: no change`. No Lab Note, no Kritik finding id; the spec's decisions are written "decision 15", never `F-15`. When a part starts, its Arkaik acceptances move to `development` through `arkaik-mcp`; never set `live`. Nothing merges without the maintainer's own yes.

## Review Focus

Inputs the spec implies and does not test, most likely first. Each has its test in the owning task.

1. **The save landed and its answer was lost**, and the person changes the words or the photo and presses again, or discards: one moment with the latest text, and its photo still there, with or without a photo to find it by. Part 2.
2. **Two quick taps** on Keep, Show or See my pebble: one call of each. Parts 3, 4, 5.
3. **A name typed, then a door or Done pressed at once:** the name is saved before leaving. Part 4.
4. **A picked connection removed meanwhile:** the person leaves the row, nobody else is added, the moment stays as it was. Part 3.
5. **A pebble made on another device while the sentence is open here:** it is not overwritten, as today. Part 5.

## The stack

| Part | Branch | PR title | Needs |
|---|---|---|---|
| 1 | `feat/1915-who-was-there-android` | `feat(android): ask who was there on the moment` | none |
| 2 | `fix/1915-keep-once-android` | `fix(android): never lose or double a moment whose answer was lost` | 1 |
| 3 | `feat/1915-moment-page-android` | `feat(android): one start page, and who sees it at the button` | 2 |
| 4 | `feat/1915-kept-page-android` | `feat(android): stay on the moment once it is kept` | 1, 2, 3 |
| 5 | `feat/1915-sentence-android` | `feat(android): make a pebble by completing a sentence` | 1, 4 |
| 6 | `feat/1915-several-photos-android` | `feat(android): keep several photos at once` | 2, 3 |
| 7 | `feat/1915-link-a-person-android` | `feat(android): link a person to a connection` | 1, 3, 4 |

Chained in that order with `gh stack` (read the `gh-stack` skill; fast-forward local `main` first; `submit --auto`, `view --json`). The six parts of the issue are all there; Part 2 is added below them because it corrects a fault that exists today and that four of them rely on.

**Parts 3 and 4 merge together** (settled 2026-12-31), so a kept moment never opens on the Path between two merges.

---

### Task 1 (Part 1): Who was there (F14)

**Screens:** the opened moment, with or without a pebble (the question, or the people); the person's page, which now lists every moment naming them; the Life step's strip, while that step exists. Canvas page 5.

**RPCs:** `set_moment_souls`. Reads `v_moments_full.souls` and `moment_souls(count)`.

**Files:**
- Modify: `core/data/MomentReadService.kt` (`souls` joins `COLUMNS`; `withSoul` filters the moment's `souls`, `inCollection` still filters `pebble`), `core/model/MomentDetail.kt`, `core/data/MomentWriteService.kt`, `core/model/MomentPayloads.kt`
- Modify: the five selects that count `pebble_souls`: three in `core/data/SoulsService.kt`, two in `core/data/ReferenceDataService.kt` → `pebbles_count:moment_souls(count)`; the count's copy says moments
- Modify: `features/path/card/{MomentPageBlocks,OpenedPage}.kt`, `features/path/{PebbleDetailScreen,PebbleDetailViewModel}.kt`; `features/profile/SoulDetail{Screen,ViewModel}.kt`
- Modify: `features/path/complete/CompleteFlowViewModel.kt`; `features/path/EditPebble{Screen,ViewModel}.kt` and `features/path/create/PebbleForm.kt` (the people row leaves Edit pebble: they are changed on the moment)
- Test: `core/model/{MomentDetailDecodingTest,MomentPayloadEncodingTest,CompletePebbleSkinPayloadTest}.kt`, `core/data/{MomentReadServiceTest,MomentWriteServiceTest}.kt`, `features/path/complete/CompleteFlowViewModelTest.kt`, `ui/WhoWasThereTest.kt` (new); fakes `FakeMomentWriteService`, `FakeMomentReadService`

**Interfaces — Produces:**
- `MomentDetail.souls: List<SoulRef>?` as decoded (null: key absent) and `MomentDetail.people: List<SoulRef>` = `souls ?: pebble?.souls.orEmpty()`
- `MomentWriteServicing.setMomentSouls(momentId: String, soulIds: List<String>)`, over `internal fun momentSoulsParams(momentId: String, soulIds: List<String>): JsonObject`
- `fun mergePeople(current: List<String>, added: List<String>): List<String>` in `core/model/MomentPeople.kt`

- [ ] **Step 1: Failing tests**

```kotlin
// MomentDetailDecodingTest — strings copied verbatim from apps/web/lib/data/__fixtures__/moments-captured.ts
WEB_MOMENTS_WITH_PEOPLE         // both rows, the bare one included → people [Léa, Tom]
ANDROID_DETAIL_BARE_NAMED       // no `souls` key, no pebble → people []
`"souls": []` with pebble.souls [Ana] → people []            // an empty list is nobody
no `souls` key with pebble.souls [Ana] → people [Ana]
// MomentReadServiceTest: the select names the column, so a fake cannot hide its absence
assertTrue("souls" in COLUMNS.split(",").map(String::trim))
// MomentWriteServiceTest: {"p_moment_id":"…","p_soul_ids":["…"]}, lowercased; nobody → "p_soul_ids":[]
// payload tests: complete_pebble, first completion, edit and card choice → no `soul_ids`, no `new_souls`
// mergePeople(["a"], ["b","a"]) == ["a","b"]
```

- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*Moment*' --tests '*CompletePebbleSkin*'`. Expected: the new cases fail. Implement the model, the reads and the write; run again: pass. Commit.
- [ ] **Step 3: Failing screen tests** in `WhoWasThereTest`: nobody → "Who was there?" / « Qui était là ? »; two picked, Done → one `setMomentSouls` with both, and their names on the page; sheet closed without Done → no call; a failed write keeps the choice, with an orange line and Retry; `soul_not_owned` re-reads the souls and drops the missing one; the person's page lists a bare moment, and deleting it from there works with no pebble id.
- [ ] **Step 4: Build.** The row opens the existing `SoulChooserSheet` with `rememberSoulCreate`. Achievements are checked after the write when the moment has a pebble. `PebbleRow` draws `BlankStone` for a bare moment.
- [ ] **Step 5: The Life step.** Its strip starts from `mergePeople(moment.people, snapshot.soulIds)`. When the set differs from the moment's, `setMomentSouls` runs before `complete_pebble`; if it fails, nothing is completed and the people stay in the snapshot. Test both orders, and that an unchanged set sends nothing. `cardSnapshot` draws that set.
- [ ] **Step 6: Gate, screen check, commit.**

**Done when:** a person noted on a bare moment is on its page and on theirs, a pebble made afterwards keeps them, and no request carries `soul_ids`.

---

### Task 2 (Part 2): One rule for every retry (F5)

**Screens:** none new; Capture, the quick moment and Home's camera behave better.

**RPCs:** `save_moment`; reads `snaps`, `voice_notes` and `v_moments_full`.

**What is wrong today.** Capture reuses the photo's id but shows a generic error when the first save had landed, and Discard, Remove or Replace then deletes the files of the moment kept. Home's camera deletes them after any failed save. A photo upload whose first answer was lost fails for ever, because "already exists" is an error; the voice's upload already handles it.

**Files:**
- Create: `core/data/KeepOnce.kt`
- Modify: `core/data/{DataError,PebbleSnapRepository,SnapUploadCoordinator}.kt`, `core/data/voice/VoiceUploadCoordinator.kt`, `core/data/MomentReadService.kt`, `core/ui/MomentErrorMessage.kt`, `features/path/capture/{CaptureFlowViewModel,QuickMomentSheet}.kt`, `features/home/camera/CameraMoment.kt`
- Test: `core/data/{KeepOnceTest,DataErrorTest,MomentReadServiceTest,SnapUploadCoordinatorTest}.kt`, `features/path/capture/CaptureFlowViewModelTest.kt`, the `CameraMoment` test under `features/home/camera/`

**Interfaces — Produces:**
- `data object DataError.Duplicate`: SQL state `23505` with the constraint's own message ("duplicate key value…"). A **named** condition raised with that state, such as `connection_already_linked`, stays `Conflict(code)`. `storedNothing()` is false for it, and every exhaustive `when` gains the case.
- `fun Throwable.isRefusal(): Boolean`: a `PostgrestRestException` with a code. A time-out, a dead connection or a bare 5xx is a lost answer
- `MomentReadServicing.momentIdOfSnap(snapId: String): String?`, `momentIdOfVoice(voiceId: String): String?`, `momentsNamed(name: String, happenedAt: OffsetDateTime): List<MomentDetail>` (the caller's own, newest first); all throw when the read fails
- `fun lostMoment(save: UnansweredSave, among: List<MomentDetail>): String?`, pure
- `@Serializable data class UnansweredSave(val snapId: String?, val voiceId: String?, val name: String?, val description: String?, val happenedAt: String)`
- `class KeepOnce(writes: MomentWriteServicing, reads: MomentReadServicing, unanswered: UnansweredSave? = null, onUnanswered: (UnansweredSave?) -> Unit = {})` with `suspend fun save(payload: MomentSavePayload): String`; it throws `SaveUnchecked` when the look-up fails
- `enum class Discarded { REMOVED, IN_USE, UNKNOWN }`; `suspend fun discardUnused(owner: suspend () -> String?, deleteFiles: suspend () -> Unit): Discarded`

**The rule** (contract 3). `KeepOnce` remembers the last payload whose save got no answer. Before the next save it looks for that moment: by its photo id, else its voice id, else by name. Found: it saves onto that id only what was changed on this phone since that attempt (photo, voice, name, words, date), so nothing added or changed from another device is removed or overwritten; `""` clears a name or words emptied here. A photo or voice removed here is removed from the moment only if it still holds one this phone sent, in any unanswered attempt, checked by id; one put there from another device stays. A new photo or voice chosen here after the attempt is sent and wins. With no memory of the attempt, nothing is removed or cleared. The attempt is remembered before the save leaves and until one is answered, through later edits and a process death. Not found: an ordinary save. The look-up fails: nothing is saved, and the screen says it could not be checked. A `Duplicate` takes the same path; with no row found, it is thrown again. One save at a time per moment: the same one asked twice shares its answer, a different one is not sent. A row the look-up cannot decode is skipped. Kept on purpose, as on iOS: if the save never reached the server and an identical bare moment exists, the retry reuses it; and if the photo or voice was replaced, or the moment deleted, from another device before the retry, nothing is found and a new moment is made. Android only: the attempt is kept in the saved state, so a crash in the foreground can bring back an older draft without it.

**A match by name** is exactly what the lost save would have made: same trimmed name, same `happened_at` to the second, same words (none equals none), no photo, no voice, no pebble, nobody noted, still at Me. A date set by hand stops at the minute, so name and date alone could find an older moment, and new words would overwrite it, or show to whoever sees it. Everything is compared with the *remembered* payload, not with what is typed now. Several matches: the newest.

**The read exists on Android.** `v_moments_full` gives every field compared, `souls` and `audience` included (`souls` joins `MomentDetail` in Part 1), and the policy of `moments` returns only the caller's rows; the filter on `user_id` is sent all the same. The date is sent at whole seconds in UTC.

- [ ] **Step 1: Failing tests** (oracle `apps/web/lib/record/keep-photo.test.ts`; the names iOS uses are kept)

```kotlin
lostAnswerThenRetryIsOneMoment(); wordsChangedAfterALostAnswer()   // the second save carries the id and the new name
photoReplacedAfterALostAnswer()                                    // found by the FIRST photo's id, saved with the new one
nameOnlyIsFoundByNameDateAndWords()                                // a name with outer spaces included
twoCoffeesAtEightAreTwoMoments()                                   // same name and minute, other words: an ordinary save
anOlderMomentIsNeverTaken()    // one case each: a photo, a voice, a pebble, a person noted, shared with someone
noWordsMatchesNoWords(); theNewestOfTwoIsTaken(); typedWordsAreNotUsedToSearch()
nothingFoundSavesNormally(); failedLookupSavesNothing(); aRefusalIsNotRemembered()
duplicateKeyFindsBySnapThenVoice(); duplicateKeyWithNoRowRethrows()
noSessionIsAFailedRead()                      // for the look-up and for discardUnused
twoSavesAtOnceMakeOneMoment(); aDifferentSaveMeanwhileIsNotSent(); anUnreadableRowIsSkipped()
aFileNamedByASaveInFlightIsNotDiscarded()     // Edit moment torn down while it saves
theUnansweredSaveSurvivesProcessDeath()                            // through SavedStateHandle
aPhotoAddedElsewhereOutlivesARestoredKeep()                         // a voice alone was kept
aPhotoReplacedElsewhereIsNotPutBack()                              // found through the voice
aNameWordsOrDateChangedElsewhereAreNotUndone()
anEditCarriedByASecondLostSaveIsStillSent()
aRetryWithNothingTouchedUndoesNothingElsewhere()                    // first attempt never landed, second did, photo replaced elsewhere
aPhotoOrVoiceRemovedHereLeavesTheOnePutThereElsewhere()
aNewPhotoOrVoiceChosenHereWins()
discardRemovesUnusedFiles(); discardKeepsAUsedFile(); discardKeepsFilesWhenTheReadFails()
alreadyExistsIsUploaded()                    // either file; the other one is still awaited; any other error fails
namedConditionWith23505StaysAConflict()      // connection_already_linked
// MomentReadServiceTest: the look-up's request filters user_id, name, happened_at
// CaptureFlowViewModelTest: discardAfterALostAnswerKeepsTheFiles(); twoTapsSendOneSave()
// CameraMomentTest: cameraKeepsTheFilesOfAFailedSave(); aLostSaveDeletesNothing()
```

- [ ] **Step 2: Run, see them fail, implement.** Each form owns one `KeepOnce`; Capture gives it a slot in `SavedStateHandle`. Every deletion of a pending file goes through `discardUnused`: replace, crop again, remove, discard, a pick that went stale. Home's camera keeps its processed photo in memory after a failure and shows its message with Retry and Discard.
- [ ] **Step 3: Gate, commit.**

**Done when:** no failure path deletes a file a moment uses, and a retry after a lost answer gives one moment, photo or not.

---

### Task 3 (Part 3): The start page and the moment page (F1 to F3, F7 to F13)

**Screens:** start page; moment page with the faces and one button; the line folded over the keyboard; the sharing sheet's Public row. Canvas pages 1, 3 and 5.

**RPCs:** `save_moment`, then `set_moment_audience`; `sharing_suggestions`.

**Files:**
- Create: `features/path/sharing/{Faces,SaveWords,SharingChoice,FacesRow,FaceShapes,KeepBar}.kt`
- Modify: `core/data/ConnectionsService.kt`, `features/path/sharing/{SharingViewModel,SharingState,SharingSheet,SharingUi}.kt`, `features/path/capture/{CaptureFlowViewModel,CaptureFlowModel,CaptureFlowState,CaptureStep,CaptureFlowScreen}.kt`, `features/path/flow/steps/{RecordPhotoStep,RecordPhotoControls,RecordMomentStep}.kt`, `features/home/HomeScreen.kt`, `navigation/{PebblesKeys,PebblesEntryProvider}.kt`
- Delete: `features/path/capture/QuickMomentSheet.kt`. The key `QuickMoment` stays decodable, and its entry shows `CaptureFlowScreen(startsAtMomentPage = true)`; Home and the onboarding hand-off open `Capture(startsAtMomentPage = true, promptReason = …)`
- Test: `features/path/sharing/{FacesTest,SaveWordsTest,SharingChoiceTest}.kt`, `features/path/capture/*`, `ui/CaptureFlowTest.kt`, `navigation/PebblesKeysTest.kt`

**Interfaces — Produces:**

```kotlin
sealed interface Face {
    data class Level(val level: MomentAudience, val on: Boolean) : Face      // Me, Connections, Public
    data class Person(val id: String, val on: Boolean) : Face
    data class Stack(val ids: List<String>, val more: Int) : Face
    data object Other : Face
}
data class Pick(val level: MomentAudience, val connectionIds: List<String>)   // people in the order tapped
fun facesFor(pick: Pick, connectionIds: List<String>?, suggested: List<String>): List<Face>  // null: not known yet
fun Pick.afterPersonTap(id: String): Pick
fun foldedFaces(pick: Pick): Pair<List<String>, Int>
fun orderSuggestions(server: List<String>?, connections: List<Connection>): List<String>
sealed interface SaveWords { data object Me; data object Connections; data object Public
    data class One(val name: String); data class Two(val first: String, val second: String); data class Many(val count: Int) }
fun saveWords(pick: Pick, names: List<String>): SaveWords
enum class SaveVerb { KEEP, SHOW }
// on ConnectionsServicing:
suspend fun sharingSuggestions(momentId: String?, limit: Int = 8): List<String>
```

`SharingChoice` is a plain state holder built with a scope, like `VoiceFormController`: connections, suggestions, pick, photo answer, `showsNothing`, `suspend fun share(momentId): ShareOutcome` (`Shared`, `Refused`, `Unchecked`, `PersonGone`). Capture and, in Part 4, the kept page own one each; `SharingViewModel` keeps the sheet.

- [ ] **Step 1: Failing rule tests** (oracles `apps/web/lib/sharing/{faces,save-words}.ts` and their tests; port every case)

```
no connection → Me(on) · Other · Public         connections unknown → Me(on) · Other · Connections · Public
two suggested → Me(on) · Léa · Tom · Other · Connections · Public
Inès picked, not suggested → Me · Inès(on) · Léa · Other · Connections · Public
3 picked → Stack(3, 0)   4 → Stack(4, 0)   5 → Stack(3, 2)   8 → Stack(3, 5)
(secret) tap Léa → people [Léa]; tap Tom → [Léa, Tom]; tap Léa again on [Léa] → secret; from connections or public → [Léa]
folded: 2 → 2; 3 → all three; 8 → two, +6
words: One, Two, Many from three, EN and FR; a name not known yet is counted, not guessed
suggestions refused by the server → the newest connections
```

- [ ] **Step 2: Implement the rules, then `FaceShapes`:** the four outlines of `apps/web/components/sharing/face-shapes.ts` on their 52 × 52 grid, parsed with `PathParser`. Commit.
- [ ] **Step 3: Failing flow tests**

```kotlin
aPickLandsOnTheMomentPageWithoutTheCropEditor(); cropOpensFromTheButtonOnThePhoto()
aRestoredPageIsAtMeWithNoPhotoAnswer()                 // restartAfterProcessDeath()
aKeptMomentNeverComesBackAsADraft()                    // process death during the audience call
aNoForThePhotoStaysWhenThePhotoChanges()               // with a usual answer of yes
theButtonWaitsForThePhotoAnswerTheFirstTime()
nothingToShowBlocksTheButtonAndSaysWhy(); oneLetterIsEnough()
keepAndShowSendsSaveThenAudienceOnce(); twoTapsStillSendOneOfEach()
aRefusedShareKeepsTheMomentAndSaysSo(); aLostShareNeverSaysOnlyYou()
aConnectionRemovedMeanwhileLeavesTheRowAndTheButtonAsksAgain()   // Review Focus 4
otherOpensTheInviteScreenWithNoConnection(); backAsksWhenSomethingIsTyped()
aSavedQuickMomentKeyStillOpensTheMomentPage()
```

- [ ] **Step 4: Build.** Start page: "Start with a picture", the button to the system photo picker, "Just write", camera, microphone. Moment page in the order of F3, one `KeepBar`. With the keyboard up (`WindowInsets.isImeVisible`) the bar is one line above it, its left part clears the focus, and the photo shrinks beside the name; when a photo answer is due the button reads `sharing.andPhoto` and closes the keyboard on the question. A crop makes a new photo id; a photo restored after a process death has no source left, so no "Crop". The "+1 karma" line under the words goes. The own level reads "Only you" / « Pour toi seulement » everywhere.
- [ ] **Step 5: Until Part 4**, a save leaves as today, "Save & make it a pebble" (offered only while the moment stays at Me) and Home's `chainsComplete` still work, and a refused share is said in a dialog with Retry, an unchecked one in the same dialog without it.
- [ ] **Step 6: Gate, screen check, commit.**

**Done when:** every entry of F1 reaches its page, and one button keeps the moment and shows it to the people it names.

---

### Task 4 (Part 4): The kept page (F4, F5, F12)

**Screens:** the kept page; the same page after the camera or a voice, with its fields and "Show to…"; the failure of a photo or a voice that was never saved. Canvas pages 1 and 2.

**RPCs:** `save_moment` (only what changed), `set_moment_audience`, `set_moment_souls`.

**Files:**
- Create: `features/path/kept/{KeptScreen,KeptViewModel,KeptModel,KeptState,PendingShares}.kt`; `PebblesKey.Kept(momentId: String, origin: CompleteOrigin = CompleteOrigin.CAPTURE, keptAtOnce: Boolean = false)`; `keptAtOnce` draws the fields and "Show to…". Home's camera passes `HOME_NEW_PEBBLE`
- Modify: `features/path/capture/*`, `features/home/{HomeScreen,HomeMomentsViewModel}.kt`, `features/home/camera/CameraMoment.kt` (the "Name it" snackbar goes), `features/path/voice/{VoiceFormController,VoiceSheetContent}.kt`, `navigation/{PebblesKeys,PebblesEntryProvider}.kt`
- Test: `features/path/kept/{KeptModelTest,KeptViewModelTest}.kt`, `ui/KeptPageTest.kt`, `features/home/HomeMomentsViewModelTest.kt`

**Interfaces — Produces:**
- `enum class KeptDoor { PEOPLE, PEBBLE, VOICE }`; `fun keptDoors(moment: MomentDetail, canRecord: Boolean): List<KeptDoor>`
- `data class KeptFields(val name: String, val description: String, val happenedAt: OffsetDateTime)`; `fun keptFieldsPayload(held: MomentDetail, typed: KeptFields): MomentSavePayload?`: only what changed, the date compared at whole seconds, no `snaps` nor `voice` key; null when nothing changed or when it would empty the moment
- `KeptViewModel.flush(): Boolean` (suspending): waits for the last text typed; false keeps the page
- `@Singleton class PendingShares`: in memory only; `set`, `get`, `clear` by moment id; cleared at sign-out in `RootViewModel`

- [ ] **Step 1: Failing rule tests** (oracles `apps/web/lib/record/{kept,pending-share,save-queue}.ts`): the doors in order, each hidden once answered; the partial payload; clearing the name of a photo moment is allowed, of a moment with nothing else is not; a picked person gone → the others are still asked for, and nobody left → no share, never a wider one; an older text is never sent after a newer one.
- [ ] **Step 2: Failing ViewModel and screen tests**

```kotlin
aFieldSavesOnBlurOnKeyboardOkBeforeEveryDoorDoneAndShowAndWhenTheAppStops()   // Review Focus 3
aNewDateAloneIsSavedOnceWhenThePickerCloses(); openingThePickerSavesNothing()
aFailedFieldSaveKeepsTheTextWithRetryAndBlocksTheDoor()
retryOfARefusedShareSendsItOnce(); checkAgainReadsTheMomentAndSendsNothing()
checkFindsItShared(); checkFindsItAtMe(); checkFindsThePersonStillLeftOut(); checkFindsItDeleted(); checkFails()
aProcessDeathForgetsThePendingShare()
aDeletedMomentClosesThePage(); doneReturnsToWhereTheFlowStarted()
showSavesTheFieldsFirst()                                       // people never see an older text
aShotOrARecordingOnAnEmptyPageIsKeptAtOnce(); onAPageWithSomethingEnteredItIsAttached()
aNoteUnderOneSecondIsThrownAway(); aFailedVoiceUploadSavesNothingAndOffersRetryAndDiscard()
```

- [ ] **Step 3: Build.** The photo and voice pages hold name, date and words (contract 14); the date uses `RecordWhenChip` and saves when its picker closes. Capture is replaced by `Kept` the way Complete replaces it today (`goBack` then `navigate`). Home's camera navigates once the moment is saved; its Retry and Discard stay on Home, from Part 2. A shot or a stopped recording is kept at once, for the person alone, only when the moment page is empty: no photo, voice, name nor words. Otherwise it is attached to the page (contract 2). Kept at once, the recorder closes on stop. Its review step (listen, redo, Keep) stays, as on iOS, wherever the recording joins something: the page, the kept page, the opened moment, Edit moment. Retry reuses the same voice id.
- [ ] **Step 4: What goes.** "Save & make it a pebble", "Just save" and the effect of `chainsComplete` (the field stays, for saved stacks). "Make it a pebble" opens `CompletePebble(momentId, origin)`; closing it returns here, and a finished pebble ends as today. `CompleteOrigin.restart()` keeps "Record another" opening the start page.
- [ ] **Step 5: A share that failed** (contract 7 and 8). Refused: "Kept for you. {name} can't see it yet" with Retry; people gone are left out, the level never widens, and with nobody left the moment stays with the person. Lost answer: the "couldn't check who can see it" line with "Check again", which only reads the moment. Now shared: the line goes, and the page says who sees it. Still at Me, or the one person to add still left out: the refused line, with Retry. Deleted: the page closes. The read fails: the line and its button stay.
- [ ] **Step 6: Gate, screen check, commit.**

**Done when:** Keep, the camera and the voice all end on this page, and no typed word is lost by any way out.

---

- [ ] **Added step: what a read may settle, and a new photo's audience** (contract 7, `717d14e04`). After a share with no answer, a read the app makes by itself settles the doubt only by finding what was asked; one the person asks for settles it either way. A value known from an earlier read is not named once a newer read fails; a saved share stays named. A list that cannot name everyone counts them. In Edit moment, the photo question names its audience; after the save the moment is read again, and if it reaches anyone more the photo stays private and the question is asked again. A read that fails shares nothing.

### Task 5 (Part 5): The sentence, to make and to edit (F17 to F28)

**Screens:** four questions, two full lists, the ceremony and its end page unchanged, Edit pebble. Canvas page 6.

**RPCs:** `complete_pebble` with `emotion_ids`; `set_moment_souls` for an older draft's people.

**Files:**
- Create: `core/model/{SentenceDraft,SentenceChoices}.kt`; `features/path/sentence/{SentenceModel,SentenceQuestions,AnswerCells,EmotionList,DomainList}.kt`
- Modify: `core/model/{CompleteSnapshot,MomentPayloads,PebbleDraft}.kt`, `features/path/complete/{CompleteFlowViewModel,CompleteFlowModel,CompleteFlowState,CompleteFlowScreen,CompleteStep,CompleteStepContent,CompleteSkin}.kt`, `features/path/EditPebble{Screen,ViewModel}.kt`, `features/path/create/PebbleForm.kt`, `features/path/PebbleDetail{Screen,ViewModel}.kt`, `core/ui/{ReferenceSlugs,ReferenceStrings}.kt`
- Delete, once `grep` finds no user: `core/model/PebbleAnswers.kt`, `features/path/flow/steps/{RecordValenceStep,RecordEmotionStep,RecordLifeStep}.kt`, `core/ui/souls/UsualSoulsStrip.kt`, the valence fan, its help sheet and `prewarmValence`, the pickers only Edit pebble used, `RecordFlowMemorying`. `RootViewModel` keeps erasing the old `recentDomains.` keys at sign-out. `ValenceGlyph` has other users: check before touching the art
- Test: `core/model/{SentenceChoicesTest,CompleteSnapshotTest,MomentPayloadEncodingTest}.kt`, `features/path/sentence/SentenceModelTest.kt`, `features/path/complete/CompleteFlowViewModelTest.kt`, `features/path/EditPebbleViewModelTest.kt`, `ui/SentenceTest.kt` (replaces the step cases of `CompleteFlowTest`, and `RecordLifeStepTest`, `ValenceFanSemanticsTest`), `LocalizationParityTest`

**Interfaces — Produces:**

```kotlin
data class SentenceDraft(val intensity: Int? = null, val positiveness: Int? = null,
    val emotionIds: List<String> = emptyList(),      // two at most, the main one first
    val domainIds: List<String> = emptyList(),       // three at most, in the order tapped
    val collectionId: String? = null, val pendingSoulIds: List<String> = emptyList())
fun tenEmotions(intensity: Int, positiveness: Int): List<String>          // slugs
fun tenDomains(withPeople: Boolean): List<String>
fun domainGroups(withPeople: Boolean): List<DomainGroup>
fun cellsWith(ten: List<String>, picked: List<String>): List<String>
enum class SentenceQuestion { DURATION, POLARITY, EMOTION, DOMAIN }
fun firstQuestion(draft: SentenceDraft): SentenceQuestion
```

`SentenceModel` takes a haptic callback and exposes a `StateFlow`, as `CompleteFlowModel` does.

- [ ] **Step 1: Failing test** `tenEmotionsMatchTheSharedTable`, key `intensity/positiveness`, the values the three clients share:

```
"3/1"  proud confident brave joyful happy amused grateful calm worried amazed
"2/1"  joyful happy amused amazed proud confident brave grateful calm worried
"1/1"  grateful calm peaceful surprised joyful happy amused proud confident ashamed
"3/0"  grateful calm peaceful surprised joyful happy amused proud confident worried
"2/0"  grateful calm peaceful surprised worried scared stressed joyful happy angry
"1/0"  grateful calm peaceful surprised angry frustrated annoyed joyful happy worried
"3/-1" sad lonely disappointed discouraged worried scared stressed angry frustrated ashamed
"2/-1" angry frustrated annoyed irritated worried scared stressed ashamed guilty sad
"1/-1" ashamed guilty embarrassed indifferent sad lonely disappointed worried scared angry
```

Also: both domain orders of F19 verbatim; the seven families hold the 38 slugs once and the four groups the 18 slugs once; an outsider takes the last unpicked cell, two outsiders the last two; a cell just cleared stays in place. Every slug has its sentence form in both languages, from the spec's appendix.

- [ ] **Step 2: Implement** (oracle `apps/web/lib/record/sentence-choices.ts`; `EmotionCategoryOrdering.order` already gives the web's family order). Commit.
- [ ] **Step 3: Failing model and draft tests** (oracle `apps/web/lib/record/sentence.ts` and its test; port every case). The pale defaults store nothing until accepted; a tap within 300 ms of a change does nothing; a third emotion or a fourth domain does nothing; clearing the main emotion promotes the second; changing answer 1 or 2 keeps the emotions; validating the domain list returns to the sentence. Drafts: a duration alone and a polarity alone both survive; an older snapshot (`emotion_id`, `domain_id`, `soul_ids`) restores its answers; its people are added to the moment's and stay in the draft until written, also when the sentence was started before the draft could be read, someone taken off here leaves the draft too, and nothing is written when the moment's people cannot be read; four stored domains are cut to three; an untouched sentence is no draft. The keys are the web's (`emotion_ids`, `domain_ids`, `soul_ids`, `collection_ids`); `emotion_id`, `domain_id` and `collection_id` are still read.
- [ ] **Step 4: Failing flow tests**

```kotlin
seeMyPebbleSendsOneCompleteWithEmotionIds(); twoTapsSendOne()
olderDraftPeopleAreWrittenBeforeCompleting(); aFailureKeepsTheSentenceWithRetry()
aPebbleMadeElsewhereIsNotOverwritten()                          // Review Focus 5
negativeAndMyMonthStillTakesTheQuietBranch()
aStartedSentenceSaysSoOnTheMomentPageAndReopensOnItsFirstOpenQuestion()
theCardIsDrawnWithTheMomentsPeopleAndBothEmotions()
questionsThreeAndFourOfferRetryWithoutReferenceData()
backClosesTheListThenGoesOneQuestionBackThenLeaves()
noStoneBeforeTheEnd(); anUnknownSlugShowsItsName()
```

- [ ] **Step 5: Build.** The hint "one, or two if you like" shows until the second emotion is picked. The question in the middle, the answers at the bottom, the answered one above it, faded. Swipes with `Modifier.draggable`; a tap that ends a swipe picks nothing. Emotion words take their family's palette colour. The question is a heading and receives the focus; answers carry their selected state; at large text sizes the grid is one column with the button pinned; reduced motion cross-fades. ✕ sits beside Back on questions 2 to 4. ✕, and Back from the first question, close without asking, since the draft is kept on the phone. Read-before-write, the proposed card, the ceremony and the end rows keep today's code.
- [ ] **Step 6: Edit pebble.** The sentence written out; each answer opens its question; the last one ends on "Save". Both emotions come back, the main one first. `emotion_ids` is sent whole; `domain_ids` and `collection_ids` only when touched, so a fourth old domain survives. Leaving with a change asks first. Collection and cards stay. No ceremony.
- [ ] **Step 6b: No collection sends nothing** (contract 13). `PebbleCompletePayload.from` sends an empty `collection_ids` today, which erases the collections of a pebble made meanwhile on another device. Leave the key out when none was chosen; keep it when one was. `domain_ids` stays required. Test both JSON payloads, and correct the class's KDoc ("sends every key").
- [ ] **Step 7: Gate, screen check with TalkBack and without any gesture, commit.**

**Done when:** a pebble is made and edited with four answers, one or two emotions, and the ceremony plays as today.

---

### Task 6 (Part 6): Several photos (F6)

**Screens:** "Several" on the start page; the photos by day; progress; the summary; naming. Canvas page 4.

**RPCs:** `save_moment`, once per photo.

**Files:**
- Create: `features/path/batch/{BatchScreen,BatchViewModel,BatchModel,BatchState}.kt`, `PebblesKey.Batch`
- Modify: `features/path/capture/{CaptureFlowScreen,CaptureFlowViewModel}.kt`, `features/path/flow/steps/RecordPhotoStep.kt`, `navigation/PebblesEntryProvider.kt`
- Test: `features/path/batch/{BatchModelTest,BatchViewModelTest}.kt`, `ui/BatchTest.kt`

**Interfaces:**
- Consumes: `KeepOnce`, one per photo, and `discardUnused` (Part 2); `keptFieldsPayload` (Part 4) for the names.
- Produces: `const val BATCH_MAX = 20`; `data class BatchItem(val snapId: String, val uri: Uri, val happenedAt: OffsetDateTime, val fromPhoto: Boolean, val status: BatchStatus, val momentId: String?)`; `fun byDay(items: List<BatchItem>, zone: ZoneId): List<BatchDay>`; `suspend fun keepBatch(items: List<BatchItem>, atOnce: Int = 2, keep: suspend (BatchItem) -> String, onChange: (BatchItem) -> Unit)`, which throws only a cancellation

- [ ] **Step 1: Failing tests** (oracle `apps/web/lib/record/batch.ts`): 25 photos → 20 and a line saying five were left out; one photo → the moment page; the photo's own date, else now; local days, oldest first; never more than two at once; the third of six fails → five kept, one named in the summary; its Retry reuses its id; a lost answer then Retry → one moment; an unreadable file fails alone; leaving during the uploads asks; achievements checked once.
- [ ] **Step 2: Run, see them fail, implement.** `PickMultipleVisualMedia(BATCH_MAX)`, and the cap again in code. Dates through `ExifCaptureDate`, before any decoding. One photo decoded at a time per worker, thumbnails through Coil. The URIs go to the batch by an in-memory hand-over, not by the key: after a process death there is nothing to resume, and the screen closes to the Path.
- [ ] **Step 3: Naming.** Skip, Next, Finish later. "Next" keeps the keyboard up. Done opens the Path on the most recent moment.
- [ ] **Step 4: Gate, screen check, commit.** Watch the memory of a real batch of twenty in the profiler on the emulator.

**Done when:** twenty photos make twenty moments at their own dates, and one failure touches no other.

---

### Task 7 (Part 7): Linking a person, and showing them the moment (F15, F16)

**Screens:** the row and the list on a person's page; the question while noting someone; "Show this moment to Tom too?". Canvas page 7.

**RPCs:** `link_soul`, `set_moment_audience`; reads `souls(id, name, connection_id)`.

**Files:**
- Create: `core/model/SoulLink.kt`, `core/data/LinkDeclines.kt`, `core/ui/souls/LinkQuestion.kt`, `features/profile/{SoulConnectionRow,SoulConnectionSheet,SoulConnectionViewModel}.kt`, `features/path/sharing/{ShowProposals,ShowToLine}.kt`
- Modify: `core/data/ConnectionsService.kt`, `features/profile/SoulDetailScreen.kt`, `core/ui/souls/{SoulChooserSheet,SoulCreate}.kt`, `features/path/sharing/SharingViewModel.kt` (opens with a person picked), `features/path/kept/*`, `features/path/PebbleDetailScreen.kt`, `RootViewModel.kt`
- Test: `core/model/SoulLinkTest.kt`, `core/data/LinkDeclinesTest.kt`, `features/path/sharing/ShowProposalsTest.kt`, `features/profile/SoulConnectionViewModelTest.kt`, `ui/SoulConnectionTest.kt`; `FakeConnectionsService`

**Interfaces — Produces:**

```kotlin
@Serializable data class SoulLink(val id: String, val name: String, @SerialName("connection_id") val connectionId: String? = null)
fun List<SoulLink>.matching(name: String, connections: List<Connection>): Connection?
// on ConnectionsServicing:
suspend fun soulLinks(): List<SoulLink>
suspend fun linkSoul(soulId: String, connectionId: String?)
interface LinkDeclining { fun isDeclined(ownerId: String, soulId: String, connectionId: String): Boolean
    fun decline(ownerId: String, soulId: String, connectionId: String); fun clearAll() }
data class ShowProposal(val soulId: String, val connectionId: String)
fun showProposals(added: List<String>, links: List<SoulLink>, connections: List<Connection>, moment: MomentDetail): List<ShowProposal>
sealed interface ShowAnswer { data class Share(val sharing: MomentSharing); data class Sheet(val connectionId: String); data object Seen; data object NotConnected }
fun acceptShow(moment: MomentDetail, connectionId: String, connections: List<Connection>?): ShowAnswer
```

- [ ] **Step 1: Failing tests.** `linkSoul`'s two bodies are those of `apps/ios/PebblesTests/Features/Connections/SoulLinkTests.swift`, compared as JSON objects:

```
{"p_connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d","p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}
{"p_connection_id":null,"p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}      // the null is sent, never dropped
matching: "ines" ~ "Inès Moreau"; "Inès Moreau" ~ "Inès Moreau"; "Moreau" → null; "In" → null;
          two connections named Léa → null, even when one is taken; already linked → null; no display name → null
showProposals: not linked, already in the people, at connections or public → none; order of adding kept;
               nothing they could see (no name, no words, no photo open to them) → none
acceptShow: Me, no photo → Share people [Tom]; Me with a photo → Sheet(Tom); people [Léa], photo on → Share [Léa, Tom], photo on
            a connection gone → NotConnected; another one gone since → left out of the share
```

- [ ] **Step 2: Implement the rules** (oracles `apps/web/lib/sharing/{proposals,link-declines}.ts`, `apps/ios/Pebbles/Features/Connections/Models/SoulLink.swift`). The body with a null is built as a `JsonObject`, because `MomentWireJson` drops nulls. Commit.
- [ ] **Step 3: The person's page**, as iOS #1935 built it, with its strings: hidden with no connection; a connection already taken says who and cannot be picked; `connection_already_linked` and `connection_not_found` have their own line and re-read the list; Undo. Commit.
- [ ] **Step 4: While noting someone.** "Yes, link" offers Undo. Picking a person whose name matches asks once; "No" is remembered on this phone for that pair, by ids, per account, and erased at sign-out. Creating one offers to add them linked or not. A failed link never loses the person.
- [ ] **Step 5: "Show this moment to Tom too?"** on the kept page and the opened moment: after the people are saved, one at a time, never while the keyboard, a sheet, the recorder or the page's own "Show to…" bar is up. The moment is read again before the share.
- [ ] **Step 6: Gate, screen check, commit.**

**Done when:** a link is made and undone from a person's page, noting that person offers to show the moment, and nothing is ever shown without a tap that names them.

---

## After the last part

- A whole pass on the Pixel 8 with the maintainer, against the canvas. Owed and named in the last PR if not done: two real accounts linked and shown a moment; a real batch of twenty; a voice kept from the start page and heard on another surface.
- The decision log already holds the web's entries: add one only where Android departs from iOS or the spec, and add those rows to the divergence table's next grooming, not in these PRs. `apps/android/CLAUDE.md`'s "Capture and Complete" and valence-fan paragraphs become stale after Part 5: list them for that same grooming.
- One journal pebble per merged part (`scripts/journal/drop-pebble.mjs`).

## Open points against iOS

Aligned on 2026-12-31 with the contract, points 1 to 17, as amended in `3cda35cde` (points 3, 4, 8 and 14), `af8504d90` (points 3, 5 and 12), `ef598e8ea` (points 6 and 12) , `4ba9638b3` and `f5f5a9399` (point 3), `b822e9994` (point 7), `717d14e04` (points 7 and 13), `2dda3e14e` (points 7 and 14), `364c034f7` (points 7, 11 and 14, which settle how the kept page is left offline) and `0e3e1619d` (point 14: a voice that blocks Done stays on screen with both buttons). Nothing in it is contested. The sentence stays one part here where iOS cuts it in two (contract 1).

**Settled by the maintainer on 2026-12-31, on both phones:** the attach rule and the voice kept on stop (contract 2), the two sentences of contract 8, and Parts 3 and 4 merged together.

**Different on purpose**

- **Photo picker:** the system's own screen, for one or several. F1's grid is a button to it.
- **Back:** the system gesture and button, on every page, with the same "ask first" as ✕. iOS has no edge swipe in its cover.
- **Pages:** the kept page and the sentence are destinations of Navigation 3; iOS swaps them inside one cover. The order seen is the same.
- **Material 3:** bottom sheets for the lists and choosers, `TopAppBar`, dialogs, ripples. The faces, the sentence and the stones keep their own shapes.
- **Home's camera** shows a failed upload on Home, with Retry and Discard, and opens the kept page once the moment exists.
- **Process death** is common on Android: the unanswered save is kept in saved state, so its retry still finds the moment afterwards. iOS remembers it in memory.
- **Person's page:** Part 7 also builds the link iOS has since #1935, with its strings.

## Lessons learned

- **The words of a button and what it sends come from one value, fixed when it is drawn.** The kept page's bar said "Show to Léa" and could retry a refused share to Tom, because one function served two buttons. Give each action its own function and hand it the person its words name.
- **A saved text needs the text it replaced beside it.** Android restores a page after a kill. Without the old value, an old draft wins silently over newer words from another device.
- **TalkBack does not hear a page behind a sheet.** A sheet and a dialog are windows of their own. One announcer per page, which waits for the window's focus, says each failure once. A line that appears together with its text is not read at all.
- **Robolectric gives no window the focus.** A test of what is spoken needs the focus set by the harness (`testing/TopWindowFocus`), or it proves nothing.
- **Never log a throwable from supabase-kt as it is.** Its message holds the whole URL, and a filter in the URL can hold a person's words.
- **A page asks for the lists it needs.** On a real phone, one cold launch lost the load that everything relied on, without a trace. Only the phone showed it.
- **When a contract grows during the work, audit the parts already built.** Its later sentences were missing from five finished parts. One corrective part at the top was cheaper than reopening five, at the price of a stack that merges whole.
- **Review the whole stack once more at the end, by angle:** data and privacy, then journeys. Both found faults that eight part reviews had passed.

## Owed

- Two real accounts: a person linked, a moment shown, and what the other one sees.
- TalkBack by hand, on a phone.
- `apps/android/CLAUDE.md`, at the next grooming: "Capture and Complete", the valence fan, `ValenceRoll` and `ValenceGlyph` describe screens that are gone.
