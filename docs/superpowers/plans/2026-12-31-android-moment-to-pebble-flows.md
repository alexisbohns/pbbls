# From Moment to Pebble, Android — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring the creation flows of `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md` (F1 to F28) to `apps/android`, mirroring iOS (#1914) with Android's own photo picker, system back and Material 3.

**Architecture:** No database work: `save_moment`, `set_moment_audience`, `set_moment_souls`, `complete_pebble` (with `emotion_ids`), `link_soul` and `sharing_suggestions` are live. Pure rules (ten emotions, domain order, faces, button words, name match, retry) go in `core/model` as plain Kotlin with JVM tests; screens are stateless composables over one `@HiltViewModel` each. Seven stacked branches, one PR each, every one leaving the app whole, because each merge ships to Play internal testing.

**Tech Stack:** Kotlin, Compose, M3 Expressive, Hilt, Navigation 3, supabase-kt, kotlinx.serialization, JUnit, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md`. Read it with this plan. The web plan (`docs/superpowers/plans/2026-12-24-web-moment-to-pebble-flows.md`) and the web modules named below are the behaviour already proven.

Paths below are relative to `apps/android/app/src/main/kotlin/app/pbbls/android/` (sources) and `apps/android/app/src/test/kotlin/app/pbbls/android/` (tests).

## Global Constraints

- Read `apps/android/CLAUDE.md` first. `core/` never imports `features/`; features never import each other; screens of another feature are reached by a `PebblesKey` and `navigation/PebblesEntryProvider.kt`.
- Back is `NavigationBackHandler` (never `BackHandler`). With something typed and unsaved, **every** way out asks first: back gesture, back button, ✕, scrim, sheet swipe.
- Every string in `res/values/strings.xml` and `res/values-fr/strings.xml` (French says "tu"). Copy is the web catalogue's, verbatim (`apps/web/lib/i18n/messages/{en,fr}.json`), unless iOS's `Localizable.xcstrings` differs by then; iOS wins.
- A question's stem and its answer are two strings, never joined in code (F27). Lists of domains use `android.icu.text.ListFormatter`.
- Errors are orange (`PebblesTheme`), never red. User-facing error copy never carries a server message.
- Ids of a snap and of a voice note are made once and reused by every attempt. Ids sent to the server are lowercased.
- Timestamps are sent with whole seconds.
- `complete_pebble` never carries `soul_ids` or `new_souls`. People are written with `set_moment_souls`, a whole set.
- Keeping and sharing are two calls, never one (F12). A share is never restored after the process died, and never replayed.
- After a failed save, uploaded files are deleted only on Discard, and only after a read shows no row uses them. If the read fails, the files stay (F5).
- After a lost answer the screen never says "only you can see it".
- Nothing new runs at rest; no new dependency; no new permission. `Data safety: no change` in every PR body.
- Branches carry `-android`. No PR body carries a Lab Note section or a Kritik finding id (write the spec's decisions as "decision 15", not in the `F-…` form).
- Each part passes, on its own, from `apps/android/`: `./gradlew ktlintCheck lint testDebugUnitTest assembleDebug`. JDK 21 and `ANDROID_HOME` per `apps/android/CLAUDE.md`; copy `secrets.properties` into the worktree before building.
- When a part is picked up, move its Arkaik acceptances to `development` with arkaik-mcp (never edit `docs/arkaik/bundle.json`, never set `live`).

## Review Focus

1. **The save landed and its answer was lost.** A second tap must find the same moment (unique violation → read its id), and no file may be deleted. Tests in Part 2.
2. **Double tap, or a tap during the write, on Keep / Show / See my pebble.** One call, one moment. Tests in Parts 2, 3, 5.
3. **Name typed, then a door or Done pressed before the field saved.** The typed name is written, not dropped. Test in Part 4.
4. **A picked person or connection removed meanwhile** (`soul_not_owned`, `connection_not_found`). The person leaves the row or the sheet, the rest stays, the button asks again. Tests in Parts 1, 3.
5. **Two people with the same first name** (soul or connection). No link is suggested when two connections match; nothing is chosen for the person. Test in Part 7.

## The stack

| # | Branch | Contains | Needs |
|---|---|---|---|
| 1 | `feat/1915-who-was-there-android` | People belong to the moment | — |
| 2 | `fix/1915-keep-once-android` | One rule for every retry | — |
| 3 | `feat/1915-moment-page-android` | Start page, moment page, faces | 2 |
| 4 | `feat/1915-kept-page-android` | Kept page, camera and voice kept at once | 1, 3 |
| 5 | `feat/1915-sentence-android` | The sentence, make and edit | 1, 4 |
| 6 | `feat/1915-several-photos-android` | 20 photos at most | 2, 3 |
| 7 | `feat/1915-link-a-person-android` | Link, and the two questions | 1, 3, 4 |

Stack commands (read the `gh-stack` skill): fast-forward local `main` first; `gh stack init` for Part 1, `gh stack add` for the others; `gh stack submit --auto`; `gh stack view --json`. PR title, body (`Part of #1915`, the last one `Resolves #1915`), labels `feat` (or `fix`) `ui` `android`, milestone M70 · Record flow.

---

### Task 1 (Part 1): Who was there (F14)

**Screens:** opened moment page (row "Who was there?" or the people, on a bare moment and on a pebble); person's page (lists bare moments too); Life step of today's Complete flow (strip starts from the moment's people).

**RPCs:** `set_moment_souls(p_moment_id, p_soul_ids)`; reads `v_moments_full.souls`, `souls` with `moment_souls(count)`.

**Files:**
- Modify: `core/data/MomentReadService.kt` (add `souls` to `COLUMNS`; `loadMomentsWithSoul` filters on the `souls` column, not `pebble`), `core/model/MomentDetail.kt` (`souls: List<SoulRef> = emptyList()` on the moment; `toPathMoment()` carries them for bare moments)
- Modify: `core/data/MomentWriteService.kt`, `core/model/MomentPayloads.kt` (drop `soulIds` from `PebbleCompletePayload`)
- Modify: `core/data/SoulsService.kt` (`pebbles_count:moment_souls(count)`)
- Modify: `features/path/PebbleDetailScreen.kt`, `features/path/card/OpenedPage.kt`, `PebbleDetailViewModel` — the row opens `core/ui/souls/SoulChooserSheet` with `rememberSoulCreate`
- Modify: `features/path/complete/CompleteFlowViewModel.kt`, `features/path/EditPebbleViewModel.kt` — people are saved with `setMomentSouls` **before** `complete_pebble`
- Test: `ui/WhoWasThereTest.kt`, `core/data/MomentSoulsDecodingTest.kt`, `core/model/MomentPayloadsTest.kt`, fakes `FakeMomentWriteService`, `FakeMomentReadService`

**Interfaces — Produces:**
- `MomentWriteServicing.setMomentSouls(momentId: String, soulIds: List<String>)`
- `momentSoulsParams(momentId: String, soulIds: List<String>): JsonObject` → `{"p_moment_id":…,"p_soul_ids":[…]}`, ids lowercased

- [ ] **Step 1: Failing tests.** `decodesPeopleFromTheWebRow` decodes `WEB_MOMENTS_WITH_PEOPLE` (copy the string verbatim from `apps/web/lib/data/__fixtures__/moments-captured.ts`; both rows give `[Léa, Tom]`); `decodesARowWithoutSouls` on `ANDROID_DETAIL_BARE_NAMED` (empty list); `columnsAskForSouls` (`assertTrue("souls" in COLUMNS.split(", "))` — the voice bug was a column a fake hid); `completePayloadHasNoSoulKeys` (encoded JSON has neither `soul_ids` nor `new_souls`); `emptySetClearsPeople` (`p_soul_ids` is `[]`).
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*MomentSouls*' --tests '*MomentPayloads*'` → FAIL.
- [ ] **Step 3: Implement.** A failed `set_moment_souls` keeps the chooser's selection, shows the orange line with Retry, and re-reads the souls on `soul_not_owned`. Achievements are checked after a create, as the chooser does today.
- [ ] **Step 4: Robolectric** `WhoWasThereTest`: add a person on a bare moment → one `setMomentSouls` call with that id, the name appears; the door's sheet dismissed unchanged → no call; a moment deleted meanwhile → the page's not-found state.
- [ ] **Step 5: Run the gate, commit** `feat(android): people belong to the moment`.

**Done when:** someone noted on a bare moment shows on its page and on the person's page, a pebble made afterwards keeps them, and no request carries `soul_ids`.

---

### Task 2 (Part 2): One rule for every retry (F5)

**Screens:** none new. Today's capture flow and Home camera stop losing or doubling a moment.

**RPCs:** `save_moment`; reads `snaps` and `voice_notes`.

**Files:**
- Modify: `core/data/PebbleSnapRepository.kt` (409/duplicate counts as uploaded, as `PebbleVoiceRepository.isAlreadyExists` does), `core/data/SnapUploadCoordinator.kt`
- Create: `core/data/KeepOnce.kt`
- Modify: `core/data/DataError.kt` (SQL state `23505` → `DataError.Duplicate`), `features/path/capture/CaptureFlowViewModel.kt`, `features/home/camera/CameraMoment.kt`
- Test: `core/data/KeepOnceTest.kt`, `core/data/DataErrorTest.kt`, `features/path/capture/CaptureFlowViewModelTest.kt`

**Interfaces — Produces:**
- `suspend fun MomentWriteServicing.saveOnce(payload: MomentSavePayload, rows: UploadedRows): String` — returns the moment id. On `Duplicate`: reads the id from `snaps` (then `voice_notes`), saves again with that id, `name` and `description` sent as `""` when cleared, and `snaps` only if the moment was found by the voice.
- `interface UploadedRows { suspend fun momentIdOfSnap(id: String): String?; suspend fun momentIdOfVoice(id: String): String? }`
- `suspend fun discardUnused(snapId: String?, voiceId: String?, rows: UploadedRows, …)` — deletes only what the reads show unused; a failed read deletes nothing.

- [ ] **Step 1: Failing tests** (web oracle: `apps/web/lib/record/keep-photo.ts`): `lostAnswerThenRetryReturnsTheSameMoment`; `duplicateFoundByVoiceResendsSnaps`; `discardKeepsAUsedFile`; `discardKeepsFilesWhenTheReadFails`; `alreadyExistsIsUploaded`; `refusedSaveKeepsTheFiles` (CameraMoment no longer calls `cancelAndCleanup` on a failed save).
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*KeepOnce*'` → FAIL.
- [ ] **Step 3: Implement.** The snap id already in `SavedStateHandle` is reused after a restore. `Duplicate` is read from the SQL state before the message branch, counts as not "stored nothing", and `momentWriteKnownErrorRes` maps it to null. Add `secondTapWhileSavingSendsOneCall` to `CaptureFlowViewModelTest`.
- [ ] **Step 4: Gate, commit** `fix(android): a retried moment is kept once`.

**Done when:** no error path deletes a file a row uses, and a retry after a lost answer gives one moment.

---

### Task 3 (Part 3): Start page and moment page (F1 to F3, F7 to F13)

**Screens:** "Start with a picture" (Several button — added in Part 6; "Just write", camera, microphone); moment page (photo with "Crop", name, when, a few words, "Add a voice", faces row, one button); folded line over the keyboard; sharing sheet with "Public" / "Anyone with the link".

**RPCs:** `save_moment` then `set_moment_audience`; `sharing_suggestions`.

**Files:**
- Modify: `features/path/capture/{CaptureFlowViewModel,CaptureFlowModel,CaptureFlowState,CaptureStep,CaptureFlowScreen}.kt`
- Delete: `features/path/capture/QuickMomentSheet.kt`; `PebblesKey.QuickMoment` stays in `PebblesKeys.kt` (saved stacks) and opens the moment page
- Create: `core/model/Faces.kt`, `core/model/ShareWords.kt`, `core/ui/sharing/{FacesRow,FaceShapes,PhotoTooQuestion}.kt`
- Modify: `core/data/ConnectionsService.kt` (`sharingSuggestions`), `features/path/sharing/*`
- Test: `core/model/{FacesTest,ShareWordsTest}.kt`, `ui/CaptureFlowTest.kt`, `features/path/capture/*`

**Interfaces — Produces:**
- `fun facesFor(pick: FacePick, suggested: List<String>, connectionCount: Int): List<Face>`, `fun FacePick.afterPersonTap(id: String): FacePick`, `fun foldedFaces(…)`, `fun suggestionOrder(server: List<String>, newest: List<String>): List<String>`
- `fun shareWords(pick: FacePick, names: List<String>, kept: Boolean): ShareWords` (`Me, Connections, Public, One, Two, Many`)
- `fun nothingToShow(name: String, words: String, hasPhoto: Boolean, sharesPhoto: Boolean): Boolean`
- `@Composable fun FacesRow(state: FacesUiState, onPick: (FacePick) -> Unit, onOther: () -> Unit, modifier: Modifier = Modifier)`
- `ConnectionsServicing.sharingSuggestions(momentId: String? = null, limit: Int = 8): List<String>`

- [ ] **Step 1: Failing tests** for the rules, same cases as `apps/web/lib/sharing/{faces,save-words}.ts`: Me picked at start; people add up; Me/Connections/Public replace; removing the last returns to Me; 3 and 4 people stack in full, 5 gives 3 + "+2"; folded shows 2 + "+N", all of 3; no connection → no hexagon, no clover, "+" invites; words for 1, 2, 8 people in EN and FR; disabled with the orange line when no name, words or shared photo, and one letter enables.
- [ ] **Step 2: Run** → FAIL. Implement the rules and the shapes (four paths copied from `apps/web/components/sharing/face-shapes.ts`, 52 × 52, drawn with `PathParser`). Commit.
- [ ] **Step 3: Failing Robolectric tests:** picking a photo lands on the page without the crop editor; "Crop" opens it; "Keep and show to Léa" calls `save_moment` then `set_moment_audience` once each; a failed second call keeps the moment and says "Kept for you. Léa can't see it yet" with Retry; a page restored after process death is at Me with no photo answer; the button waits for "The photo too?" the first time; a removed connection (`connection_not_found`) leaves the row; two taps on the button send one `save_moment` and one `set_moment_audience`; the level of one's own reads "Only you" / "Pour toi seulement".
- [ ] **Step 4: Implement.** Pick state is **not** in `SavedStateHandle`. The photo shrinks beside the name when the keyboard is up (`WindowInsets.isImeVisible`); no question opens then. The onboarding prompt stays. `chainsComplete` stays in this part (Home "New pebble" still goes on to the pebble) and leaves in Part 4.
- [ ] **Step 5: Gate, commit** `feat(android): a start page and one moment page`.

**Done when:** every entry of F1 reaches the right page, and a moment can be kept and shown from it in one button.

---

### Task 4 (Part 4): The kept page (F4, F5, F12)

**Screens:** kept page (object, who sees it, doors "Who was there?", "Make it a pebble", "Add a voice"; "Done"); photo screen and voice screen (same page, fields saved as they are left, "Show to…"); upload-failed screen with Retry and Discard.

**RPCs:** `save_moment` (partial), `set_moment_souls`, `set_moment_audience`.

**Files:**
- Create: `features/path/kept/{KeptScreen,KeptViewModel,KeptModel,KeptState}.kt`; `PebblesKey.Kept(momentId, origin)`
- Modify: `features/home/camera/CameraMoment.kt` and `features/home/HomeScreen.kt` (camera opens the kept page; the "Saved at … — Name it" snackbar goes), `navigation/{PebblesKeys,PebblesEntryProvider,Navigator}.kt`, `features/path/capture/*` (save lands on the kept page; "Save & make it a pebble" and `chainsComplete` behaviour go)
- Test: `features/path/kept/KeptViewModelTest.kt`, `ui/KeptPageTest.kt`

**Interfaces — Produces:**
- `fun keptDoors(moment: MomentDetail, canRecord: Boolean): List<KeptDoor>` (`People, Pebble, Voice`)
- `fun keptFieldsPayload(saved: MomentDetail, typed: KeptFields): MomentSavePayload?` — changed fields only, no `snaps`/`voice` keys; `null` when unchanged or when it would empty the moment

- [ ] **Step 1: Failing tests** (oracle `apps/web/lib/record/kept.ts`): doors hidden when answered; partial payload; blur, keyboard OK, Done and each door all write the typed name; a failed write keeps the text with Retry; after a lost answer the page says the changes were not checked; the moment deleted meanwhile closes the page; failed camera upload keeps the bytes and offers Retry/Discard; Discard uses `discardUnused`; stopping the recorder on the start page saves a voice-only moment and opens this page; a note under 1 s is thrown away.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** The pending upload lives in an `@Singleton` holder (bytes are kept until picked or the process dies). "Done" returns to `origin`; back from a door returns here; a finished pebble ends as today. "Make it a pebble" opens `CompletePebble(momentId)` until Part 5.
- [ ] **Step 4: Gate, commit** `feat(android): a kept moment offers what comes next`.

**Done when:** camera, voice and Keep all end on this page, and no typed word is lost on any way out.

---

### Task 5 (Part 5): The sentence, make and edit (F17 to F27)

**Screens:** four questions (duration, polarity, emotions, domains), the two "All" lists, edit on the same four ending on "Save", the after-ceremony rows (collection, who can see).

**RPCs:** `complete_pebble` with `emotion_ids`, without people keys; `save_moment` / `set_moment_audience` from the end rows as today.

**Files:**
- Create: `features/path/sentence/{SentenceScreen,SentenceViewModel,SentenceModel,SentenceState,EmotionListSheet,DomainListSheet}.kt`, `core/model/{SentenceChoices,DomainGroups}.kt`
- Modify: `core/model/{PebbleAnswers,CompleteSnapshot,PebbleDraft,MomentPayloads,MomentDetail}.kt`, `features/path/complete/*` (keeps the ceremony, card choice and end screen; loses Valence, Emotion, Life), `features/path/EditPebble*`
- Delete once unused: `flow/steps/{RecordValenceStep,RecordEmotionStep,RecordLifeStep}.kt`, the recent-domains part of `RecordFlowMemorying`, the valence help
- Test: `core/model/SentenceChoicesTest.kt`, `features/path/sentence/SentenceModelTest.kt`, `ui/SentenceTest.kt` (replaces `CompleteFlowTest` and `RecordLifeStepTest` cases)

**Interfaces — Produces:**
- `fun tenEmotions(intensity: Int, positiveness: Int, emotions: List<EmotionRef>, order: EmotionCategoryOrdering): List<EmotionRef>` — 4, 3, 2, 1 from the first four families, gaps filled in family order
- `fun cellsWith(ten: List<T>, picked: List<String>): List<T>` — an outsider takes the last unpicked cell; cells do not move while picking
- `fun domainOrder(withPeople: Boolean): List<String>` (slugs, F19); `sealed interface SentenceAction`, `fun reduceSentence(state: SentenceState, action: SentenceAction): SentenceState`

- [ ] **Step 1: Failing test** `tenEmotionsMatchTheSharedTable`, key `intensity/positiveness`, expected verbatim:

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

Plus both domain orders (with people: friends, family, partner, dating, community, hobbies, travel, work, health, selfcare; nobody: work, hobbies, health, selfcare, fitness, travel, tasks, identity, friends, family).

- [ ] **Step 2: Run** → FAIL. Implement the two rules (family and group membership as in `apps/web/lib/record/sentence-choices.ts`). Commit.
- [ ] **Step 3: Failing flow tests** (oracle `apps/web/lib/record/sentence.ts`): nothing stored until a default is accepted; 300 ms settle after a tap; second tap on a chosen emotion clears it and promotes the other; at two the rest fade; three domains in the order tapped; domain list's validate returns to the sentence; "See my pebble" sends one call; a failure keeps the sentence with Retry; `negative + my month` still takes the quiet branch; an old `CompleteSnapshot` with `emotion_id`, `domain_id` and `soul_ids` restores, its people added with `set_moment_souls` on top of the moment's, never replacing, and kept in the draft until written; an untouched sentence leaves no draft; a started one shows "You started this" on the moment's page and reopens on its first unanswered question; two taps on "See my pebble" send one `complete_pebble`.
- [ ] **Step 4: Implement** the screen: question in the middle, answers at the bottom, answered ones move up and fade; swipes of F21 with `draggable`, each with a tap equivalent, a tap ending a swipe never picks; system back goes one question back, from the first asks first if something was answered, erases nothing. Heading semantics on the question, `selected` on answers, focus moves to the new question; reduced motion cross-fades; large text scrolls with the button pinned. No stone, glyph or result colour before "See my pebble".
- [ ] **Step 5: Edit.** Same four questions filled from the pebble (up to three domains, both emotions; a legacy set of more domains is kept unless the question is answered again), ends on "Save", no ceremony; collection and cards untouched.
- [ ] **Step 6: Gate, commit** `feat(android): a pebble is one sentence`.

**Done when:** a pebble is made and edited by four answers, the ceremony plays as today, and the three clients give the same ten emotions.

---

### Task 6 (Part 6): Several photos (F6)

**Screens:** "Several" on the start page; review by day ("Secret by default at this step", "Keep all N for me"); progress; summary with names and Retry; naming (Skip, Next, Finish later).

**RPCs:** `save_moment` per photo; achievements checked once at the end.

**Files:**
- Create: `features/path/batch/{BatchScreen,BatchViewModel,BatchModel,BatchState}.kt`, `PebblesKey.Batch`
- Test: `features/path/batch/{BatchModelTest,BatchViewModelTest}.kt`, `ui/BatchTest.kt`

**Interfaces — Consumes:** `saveOnce` (Part 2). **Produces:** `const val BATCH_MAX = 20`; `data class BatchItem(snapId, uri, happenedAt: Instant, status, momentId: String?)`; `fun byDay(items, zone: ZoneId): List<BatchDay>`; `suspend fun keepBatch(items, atOnce = 2, keep: suspend (BatchItem) -> String, onChange: (BatchItem) -> Unit)` (never throws except cancellation).

- [ ] **Step 1: Failing tests** (oracle `apps/web/lib/record/batch.ts`): 25 picked → 20 and "5 were left out"; dated from the photo, else now; grouped by local day, oldest first; never more than two in flight; one failure leaves the others kept, named in the summary; a lost answer then Retry gives one moment; leaving while uploading asks; achievements checked once.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** with `PickMultipleVisualMedia(20)` (the system picker may not cap: cap in code), the photo's date read with `androidx.exifinterface` as the single pick does today, images decoded and compressed two at a time only (memory). Nothing resumes after process death; back to the Path with the latest focused.
- [ ] **Step 4: Gate, commit** `feat(android): keep several photos at once`.

**Done when:** twenty photos from the Pixel make twenty moments dated from the photos, with the app's memory steady.

---

### Task 7 (Part 7): Linking a person, and the two questions (F15, F16)

**Screens:** person's page row and connection list (mirror of iOS PR #1935, `SoulConnectionRow` / `SoulConnectionSheet`); "Show this moment to Tom too?" line; "Is Léa one of your connections?" line when noting someone; "Add Inès and link" in the chooser.

**RPCs:** `link_soul(p_soul_id, p_connection_id)`, `set_moment_audience`, reads `souls(id, name, connection_id)`.

**Files:**
- Create: `core/model/SoulLink.kt`, `core/model/LinkProposals.kt`, `features/profile/SoulConnection{Row,Sheet,ViewModel}.kt`, `core/data/LinkDeclines.kt` (DataStore or the existing prefs seam)
- Modify: `core/data/ConnectionsService.kt`, `features/profile/SoulDetail*`, `features/path/kept/*`, `features/path/PebbleDetailScreen.kt`, `core/ui/souls/SoulChooserSheet.kt`
- Test: `core/model/{SoulLinkTest,LinkProposalsTest}.kt`, `ui/SoulConnectionTest.kt`

**Interfaces — Produces:**
- `data class SoulLink(id: String, name: String, connectionId: String?)`
- `ConnectionsServicing.soulLinks(): List<SoulLink>`, `linkSoul(soulId: String, connectionId: String?)`
- `linkSoulParams(…): JsonObject` — **explicit** `"p_connection_id": null` to unlink (the app's `Json` drops nulls, so build the object by hand)
- `fun matchingConnection(name: String, connections: List<ConnectionChoice>, taken: Set<String>): String?` — NFD, strip marks, trim, lowercase; full name or first word; two candidates → null
- `fun showProposals(added: List<String>, links: List<SoulLink>, sharing: MomentSharing): List<ShowProposal>`; `fun acceptShow(proposal, sharing, hasPhoto): ShowAction` (`Share`, `OpenSheet`, `AlreadySeen`, `NotConnected`)

- [ ] **Step 1: Failing tests:** `linkParamsSendNullToUnlink` expects the two bodies of `apps/ios/PebblesTests/Features/Connections/SoulLinkTests.swift` verbatim (`{"p_connection_id":"0b8f7c6e-3f0e-4e0f-9a43-0f7f0d1b2c3d","p_soul_id":"5dabcb08-96a0-4ee0-8ae6-c247aec58ca8"}` and the `null` one); matching cases (accents, first word, two same first names, already taken); proposal rules: at people → add Tom, stored photo answer stands; at Me without photo → people [Tom]; at Me with photo → sheet with Tom picked; connections or public → nothing; one at a time, in the order added; never with the keyboard up; not while the page's own "Show to…" bar is up; sharing re-read before the write.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement** the person's page first (refusals `connection_already_linked`, `connection_not_found`; row hidden with no connection; Undo), commit; then the two questions. A "No" to the link is kept on the device for that soul and connection pair, per account.
- [ ] **Step 4: Gate, commit** `feat(android): a person can be a connection`.

**Done when:** the link is made and undone from a person's page, noting that person offers to show the moment, and nothing is ever shown without a tap that names them.

---

## After the last part

- Robolectric and unit suites green on the tip of the stack; then a pass on the Pixel 8 against the canvas, side by side, in French, with large text and the keyboard up on every screen with a field. Writes on the maintainer's account only with their yes.
- Owed checks to name in the last PR: a real upload heard on web, a link and "Show" between two real accounts, a real batch of 20.
- `docs/decisions/log.md`: one entry only if a part departed from the spec.

## Open points against iOS

The iOS plan was not on the remote when this was written. Each line is a guess to confirm or correct.

**Guesses about iOS**

1. **Order of work.** Android goes people → retry rule → start and moment page → kept → sentence → batch → link. iOS's order may differ; Android does not depend on it.
2. **Wording.** The web catalogue verbatim (`face.*`, `keep.*`, `show.*`, `photoToo`, `record.sentence.*`, `souls.link.*`). PR #1935 already worded the link row differently ("This link is yours. Léa will never know, and nothing is shared."): for the person's page Android takes iOS's strings.
3. **Lost answer on a save.** Unique violation → read the id from `snaps`, then `voice_notes`, then save again on that id. A moment with a name only has neither: as on the web, a lost answer there can give two moments, unless iOS makes the moment id on the phone (`save_moment` accepts `id`). Worth settling in the contract.
4. **Ids.** One snap id per picked photo and one voice id per recording, reused by every attempt and after a restore.
5. **Share after a restore.** Never restored: the page comes back at Me with no photo answer, and a failed second call kept in memory only.
6. **After a lost second call.** "Kept, but we couldn't check who can see it" and no Retry; Retry only for a share known to have failed.
7. **Upload failed, app killed.** The bytes are gone and nothing was saved. Android does not write them to disk for a later launch.
8. **Old drafts.** People in an old draft are added to the moment's, never replacing.
9. **Edit with more than three domains** (legacy): kept unless the domain question is answered again.
10. **Quick moment.** The sheet goes and the shortcut opens the moment page (F1), although iOS has its own form today.
11. **Home camera.** Opens the kept page; the "Saved at — Name it" toast goes.
12. **Crop.** A button on the photo; it no longer opens by itself (F3), on both phones.
13. **"Show this moment to Tom too?"** waits while the page's own "Show to…" bar is up, as on the web.
14. **Back from a sentence.** Goes one question back and erases nothing; from question 1 it asks first if something was answered. Questions 2 to 4 also carry ✕, as on the web.

**Android differs on purpose**

- Photo grid and "Several": the system Photo Picker, outside the app, with no permission. F1's "grid" is the start page's button to it.
- Camera: the system camera app (F2).
- System and predictive back through `NavigationBackHandler`, with the ask-first rule.
- Material 3 bottom sheets for the lists, dialogs and the sharing sheet; `TopAppBar` for back and ✕; Material ripples and buttons. The faces, the sentence and the stone keep their own shapes.
- Process death restores typed fields (`SavedStateHandle`), never a share.
