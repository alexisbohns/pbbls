# From Moment to Pebble, iOS — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Subagents run on Opus 5.6.

**Goal:** Bring the creation flows of the spec (F1 to F28) to the iPhone: people on the moment, sharing chosen at the save, a kept page with doors, a pebble as one sentence, several photos at once, and the two questions asked while noting someone.

**Architecture:** No database work: every RPC is live. Pure rules (faces, button words, ten emotions, sentence, batch, retry) are Swift value types with no view and no client; one `@Observable` model per screen; stores injected as closures, as `SharingStore` does. One full-screen cover (`CaptureFlowView`) swaps its pages in place, as it already swaps Capture for Complete. Eight stacked branches, each leaving the app whole, because each merge to `main` ships to TestFlight Private.

**Tech Stack:** SwiftUI iOS 17, Swift 5.9, `@Observable`, PhotosUI, supabase-swift, Swift Testing, xcodegen.

**Spec:** `docs/superpowers/specs/2026-12-24-moment-to-pebble-flows-design.md` (F1 to F28, edge cases, appendix, "What the web shipped"). Behaviour oracle: the web modules named in each task. Issue #1914, milestone M70 · Record flow.

Source paths are relative to `apps/ios/Pebbles/`, test paths to `apps/ios/PebblesTests/`.

## Global Constraints

- iOS 17 APIs only, no `if #available`. No new dependency, permission or usage description. `Data safety: no change` in every PR body.
- `project.yml` is the source: run `xcodegen generate` after adding or removing a file. Colours are `Color.pebbles.<role>` only.
- Every string is in `Resources/Localizable.xcstrings`, en and fr, inserted as text at an anchor, never by rewriting the file. Wording is the web catalogue's, verbatim (`apps/web/lib/i18n/messages/{en,fr}.json`), except the lines in "Contract for Android". Keys stay the English text, as in this app, except `sentence.emotion.<slug>` and `sentence.domain.<slug>`.
- French says "tu". Errors are orange (`Color.pebbles.error`), never red. No error shows a server message.
- A question's stem and its answer are two strings, never joined in code (F27). Lists of names use `.formatted(.list(type: .and))`.
- Ids are sent lowercased, timestamps in whole seconds, truncated.
- `complete_pebble` never carries `soul_ids` or `new_souls`. People go through `set_moment_souls`, always the whole set.
- Keeping and sharing are two calls (F12). Nothing is ever shared without a tap that names who.
- Views never build a `SupabaseClient`. Every failed call is logged with `os.Logger`, text at `.private`.
- Nothing new runs at rest.
- The ceremony, the stones, "Its card" and the collection row after it are not touched.
- PR: title in conventional commits, body starts `Part of #1914` (the last one `Resolves #1914`), labels `feat` (Part 2: `fix`) `ui` `ios`, milestone M70. No Lab Note, no Kritik finding id: write the spec's decisions as "decision 15", never `F-…`.
- Before a PR: `npm run lint --workspace=@pbbls/ios`, then the full suite, then the generic build.
- When a part is picked up, move its Arkaik acceptances to `development` with arkaik-mcp. Never edit `docs/arkaik/`, never set `live`.

**Running tests.** The `test` script names a shared simulator. Use one of this stream's own, once: `xcrun simctl create "iPhone 17 flows-ios" "iPhone 17"`. Then, from `apps/ios`:

```bash
xcodebuild test -scheme Pebbles -destination "id=$SIM" -derivedDataPath "$SCRATCH/dd-flows-ios" -only-testing:PebblesTests/<SuiteTypeName>
```

Filter by suite, never by single test: a single Swift Testing name matches nothing and passes. Check that the run reports the expected number of tests.

## Review Focus

1. **The save landed and its answer was lost, then the person changed the words or the photo and tapped again.** One moment, holding the latest text and photo. Tests in Task 2.
2. **Two quick taps on Keep, Show, See my pebble or Validate.** One call. Tests in Tasks 3, 4, 5.
3. **A name typed, then a door, Done, or the app sent to the background before the field saved.** The name is written, or the page stays with Retry. Test in Task 4.
4. **A person or a connection removed on another device meanwhile.** They leave the row, the others stay, and the moment never becomes more visible than asked. Tests in Tasks 1, 3.
5. **The phone locked while twenty photos are leaving.** Those not sent are named with Retry on return, and Retry never doubles one. Test in Task 7.

## The stack

| # | Branch | In one line | Needs |
|---|---|---|---|
| 1 | `feat/1914-who-was-there-ios` | People belong to the moment | — |
| 2 | `fix/1914-keep-once-ios` | One rule for every retry | — |
| 3 | `feat/1914-moment-page-ios` | Start page, moment page, faces, sharing at the save | 2 |
| 4 | `feat/1914-kept-page-ios` | The kept page; camera and voice kept at once | 1, 3 |
| 5 | `feat/1914-sentence-ios` | Making a pebble is one sentence | 1, 4 |
| 6 | `feat/1914-edit-sentence-ios` | Editing is the same sentence; old pickers go | 5 |
| 7 | `feat/1914-several-photos-ios` | Up to 20 photos, one moment each | 2, 3 |
| 8 | `feat/1914-two-questions-ios` | "Show to Tom too?" and "also your connection?" | 1, 4 |

`-ios` in every slug: without it Vercel deploys each push. Read the `gh-stack` skill, fast-forward `main`, `gh stack init` for the first, `gh stack add` for the others, `gh stack submit --auto`, then set title, body, labels and milestone with `gh pr edit`. A fix to a lower part is made in that part, then `gh stack rebase --upstack`. Nothing merges without the maintainer's yes for that merge.

**Settled by the maintainer on 2026-12-31:**

1. Parts 3 and 4 land as one merge (`gh stack merge` up to Part 4), so TestFlight never sees the bridge of Task 3 Step 5.
2. The two new sentences of contract point 8 stand as written, with "Check again" / « Vérifier à nouveau ».
3. A shot or a recording taken from a moment page that is not empty is attached to it.
4. A voice recorded on an empty page is kept at once on stop, with no listen step.

---

### Task 1 (Part 1): Who was there (F14)

**Screens:** the opened moment page, bare or with a pebble, gains a row "Who was there?" / the names; a person's page lists bare moments too; People's "who?" prompt opens the same chooser instead of the edit form; the Life step of today's flow starts from the moment's people.

**RPCs:** `set_moment_souls(p_moment_id, p_soul_ids)`. Reads `v_moments_full.souls`, `moment_souls`.

**Files:**
- Modify: `Services/MomentsService.swift` (`souls` in `detailColumns`; `moments(taggedWithSoul:)` reads `moment_souls` and filters by moment id), `Services/MomentWriteError.swift`
- Modify: `Features/Path/Models/MomentDetail.swift`, `Features/Path/Models/CompletePebblePayload.swift` (drops `soulIds`)
- Modify: the four `pebbles_count:pebble_souls(count)` selects, to `pebbles_count:moment_souls(count)`: `Services/ReferenceDataService.swift`, `Features/Tabs/SoulRoute.swift`, `Features/Profile/Lists/SoulsListView.swift`, `Features/Profile/Sheets/CreateSoulSheet.swift`; the count now says "moments"
- Create: `Features/Souls/{WhoWasThereModel,WhoWasThereSheet}.swift`
- Modify: `Features/Path/Card/{HeldCardPage,MomentPageBlocks}.swift`, `Features/Path/Card/Logic/PageBlocks.swift`, `Features/Profile/Lists/SoulsListView.swift`, `Features/Complete/{CompleteFlowView,CompleteFlowModel}.swift`, `Features/Path/{EditPebbleSheet,PebbleFormView}.swift` (the souls row and `scrollsToSouls` go)
- Test: `Moments/{MomentPeopleTests,MomentDetailDecodingTests,CompletePebblePayloadEncodingTests,MomentsServiceTests}.swift`, `Moments/MomentFixtures+Web.swift`, `Features/Souls/WhoWasThereModelTests.swift`

**Interfaces — Produces:**
- `MomentDetail.people: [SoulRef]`: the `souls` key when present, even empty; the pebble's souls only when the key is absent
- `struct SetMomentSoulsParams: Encodable { init(momentId: UUID, soulIds: [UUID]) }`; `MomentsService.setSouls(momentId: UUID, soulIds: [UUID]) async throws`
- `enum MomentPeople { static func merged(_ current: [UUID], adding: [UUID]) -> [UUID] }`
- `@Observable final class WhoWasThereModel { init(momentId: UUID, saved: [UUID], write: (UUID, [UUID]) async throws -> Void, reloadSouls: () async -> Void); var selection: [UUID]; func done() async -> Bool }`

- [ ] **Step 1: Failing tests.**
  - `decodesPeopleFromTheWebRow`: `WEB_MOMENTS_WITH_PEOPLE`, copied verbatim from `apps/web/lib/data/__fixtures__/moments-captured.ts`; `people.map(\.name) == ["Léa", "Tom"]` for each row
  - `emptySoulsMeansNobody`: `"souls": []` with a pebble holding souls gives `[]`; `absentSoulsFallsBackToThePebble`
  - `detailColumnsAskForSouls`: `MomentsService.detailColumns` split on `", "` contains `"souls"`
  - `completePayloadHasNoPeopleKeys`: neither `soul_ids` nor `new_souls` in the JSON of a full draft
  - `soulsParamsAreLowercasedAndEmptyClears`: `{"p_moment_id":"…","p_soul_ids":[]}`, the array present
  - `mergedKeepsOrderWithoutDoubles`: `["a"]` adding `["b","a"]` gives `["a","b"]`
  - model: unchanged Done writes nothing; dismiss without Done writes nothing; a failure returns `false`, keeps `selection`, a second `done()` retries; `soul_not_owned` calls `reloadSouls`, drops the missing person, keeps the others and does not write by itself; two `done()` calls at once write once
- [ ] **Step 2:** Run the four suites → FAIL.
- [ ] **Step 3: Implement.** The sheet is `SoulChooserSheet` with a "Done" that waits for the write. After a write on a moment with a pebble: karma read before and after, announced as `EditPebbleSheet` does today, and `achievements.fireCheck()`. The moment deleted meanwhile (`moment_not_found`) closes the page. The row sits after "who can see it" in `PageBlocks.shown`; the Path keeps reading `pebble.souls`.
- [ ] **Step 4: Today's flow.** At start the strip takes `MomentPeople.merged(moment.people, adding: draft.soulIds)`. Just before `completePebble`, `setSouls` is called if the set differs. If the moment's people could not be read, read them again then; if that fails too, the flow shows its error and writes nothing, so nobody is erased. Tests in `CompleteFlowModelTests`: `anOldDraftAddsItsPeople`, `unknownPeopleBlockTheWrite`.
- [ ] **Step 5:** Lint, full suite, commit `feat(ios): people belong to the moment`.

**Done when:** someone noted on a bare moment shows on its page and on the person's page, the pebble made later has them, and no request carries `soul_ids`.

---

### Task 2 (Part 2): One rule for every retry (F5)

**Screens:** none new. Capture, Home's camera and Edit moment stop doubling a moment or deleting a photo in use.

**RPCs:** `save_moment`. Reads `snaps`, `voice_notes`, `v_moments_full`.

**Files:**
- Create: `Services/KeepOnce.swift`, `Features/PebbleMedia/StorageDuplicate.swift` (`isAlreadyExists` moved from `PebbleVoiceRepository`)
- Modify: `Services/MomentsService.swift`, `Services/MomentWriteError.swift`, `Features/PebbleMedia/{PebbleSnapRepository,SnapUploadCoordinator}.swift`, `Features/PebbleMedia/Voice/VoiceUploadCoordinator.swift`, `Features/Capture/CaptureFlowView.swift`, `Features/Home/Shortcuts/CameraMomentCoordinator.swift`, `Features/Path/EditMomentSheet.swift`
- Test: `Services/KeepOnceTests.swift`, `SnapUploadCoordinatorTests.swift`, `Features/Home/CameraMomentTests.swift`

**Interfaces — Produces:**
- `enum WriteFailure: Equatable { case refused(MomentWriteError?), unanswered; init(_ error: Error) }`: a `PostgrestError` with a code is a refusal; anything else is unanswered
- `struct KeepStore { var save: (SaveMomentPayload) async throws -> UUID; var momentOfSnap: (UUID) async throws -> UUID?; var momentOfVoice: (UUID) async throws -> UUID?; var momentsNamed: (String, Date) async throws -> [MomentDetail] }` (the caller's own rows, newest first)
- `static func KeepOnce.lostMoment(of payload: SaveMomentPayload, among rows: [MomentDetail]) -> UUID?`
- `@MainActor final class KeepOnce { init(store: KeepStore); func save(_ payload: SaveMomentPayload) async throws -> UUID }`
- `enum DiscardOutcome { case removed, inUse, unknown }`; `PebbleSnapRepository.discardUnused(snapId:userId:) async -> DiscardOutcome` and its voice twin

**The rule.** `KeepOnce` remembers the last payload whose save was *unanswered*. The next save first looks for that moment: by its photo id, else its voice id, else, with neither, by name. A match by name must be exactly what the lost save would have made: same trimmed name, same `happened_at` to the second, same words (none equals none), no photo, no voice, no pebble, nobody noted, still at Me. A date picked by hand stops at the minute, so name and date alone could find an older moment, and new words would then overwrite it, or show to whoever sees it. All of it is compared with the *remembered* payload, not with what is typed now. Several matches: the newest. Found: save onto that id, with `name` and `description` always sent (`""` clears) and `snaps` only when they differ from the remembered ones. Not found: an ordinary save. The lookup fails: throw unanswered, save nothing. A `23505` takes the same path. `save_moment` cannot take a new id from the phone: an `id` it does not know is `moment_not_found`.

- [ ] **Step 1: Failing tests**, oracle `apps/web/lib/record/keep-photo.test.ts`: `lostAnswerThenRetryIsOneMoment`; `wordsChangedAfterALostAnswer` (second payload carries the id and the new name); `photoReplacedAfterALostAnswer` (found by the *first* snap id, saved with the new snap); `nameOnlyIsFoundByNameDateAndWords`; `twoCoffeesAtEightAreTwoMoments` (same name and minute, other words: an ordinary save); `anOlderMomentIsNeverTaken` (one case each: a photo, a voice, a pebble, a person noted, shared with someone); `noWordsMatchesNoWords`; `theNewestOfTwoIsTaken`; `typedWordsAreNotUsedToSearch`; `nothingFoundSavesNormally`; `failedLookupSavesNothing`; `duplicateKeyFindsBySnapThenVoice`; `duplicateKeyWithNoRowRethrows`; `aRefusalIsNotRemembered`; `alreadyExistsIsUploaded` for a photo, when either of its two files is already there; `discardKeepsAUsedFile`; `discardKeepsFilesWhenTheReadFails`; `cameraKeepsTheFilesOfAFailedSave`.
- [ ] **Step 2:** Run → FAIL. **Step 3: Implement.** Both files of a photo must be uploaded or already there: the thumbnail's answer is awaited even when the original reports a duplicate. Every delete of a *pending* photo or voice goes through `discardUnused`. `purgeDetached` stays as it is: it runs only after a successful save.
- [ ] **Step 4:** Lint, full suite, commit `fix(ios): a retried moment is kept once`.

**Done when:** no error path can delete a file a row uses, and a retry after a lost answer gives one moment, photo or not.

---

### Task 3 (Part 3): Start page, moment page, faces (F1 to F3, F7 to F13)

**Screens:** "Start with a picture" (grid, "Just write", camera, microphone); "Your moment" (photo with "Crop", name, when, a few words, "Add a voice", faces, one button); the folded line over the keyboard; the people and "Other" sheets. "Several" appears in Task 7.

**RPCs:** `save_moment`, then `set_moment_audience`; `sharing_suggestions`; `profiles.default_share_photos`.

**Files:**
- Create: `Features/Sharing/Faces/{FaceRules,ShareWords,FaceShape,FacesRow,FoldedFacesBar,PeopleFacesSheet,PhotoTooQuestion,AudienceChoice}.swift`, `Features/Capture/{RecordEntry,KeepFlow}.swift`
- Modify: `Features/Capture/{CaptureFlowView,CaptureFlowModel,CaptureStep}.swift`, `Features/Record/Steps/{RecordMomentStep,RecordPhotoStep,RecordPhotoControls}.swift`, `Services/ConnectionsService.swift`, `Features/Sharing/{MomentSharing,SharingModel,SharingSheet,PhotoAnswer}.swift`, `Features/Home/HomeView.swift`, `Features/Path/PathView.swift`, `Features/Profile/Lists/SoulsListView.swift`
- Delete: `Features/Capture/QuickMomentForm.swift`, `CaptureDraftAutosaver.parksDraft` and `park()`
- Test: `Features/Sharing/{FaceRulesTests,ShareWordsTests,AudienceChoiceTests}.swift`, `Features/Capture/{KeepFlowTests,CaptureFlowModelTests,CaptureStepTests}.swift`, `Services/SharingSuggestionsTests.swift`, `References/RecordFlowReferences.swift`

**Interfaces — Produces:**
- `struct FacePick: Equatable { var level: MomentAudience; var people: [UUID]; static let me; func tapping(person: UUID) -> FacePick; func choosing(_ level: MomentAudience) -> FacePick }` (people in the order picked)
- `enum Face: Equatable { case me(on: Bool), person(UUID, on: Bool), stack([UUID], more: Int), other, connections(on: Bool), everyone(on: Bool) }`
- `enum FaceRules { static func faces(pick:connections: [UUID]?, suggested: [UUID]) -> [Face]; static func folded(_ pick: FacePick) -> (ids: [UUID], more: Int); static func suggestions(server: [UUID]?, connections: [UUID]) -> [UUID] }`
- `enum ShareWords: Equatable { case me, one(String), two(String, String), many(Int), connections, everyone; init(pick: FacePick, names: [String]); var keep: String; var show: String; var notYet: String }`
- `@Observable final class AudienceChoice`: pick, `PhotoAnswer`, suggestions, `nothingToShow: Bool`, `isAnswered: Bool`, `sharing: MomentSharing`
- `ConnectionsService.sharingSuggestions(momentId: UUID?, limit: Int = 8) async throws -> [UUID]` (`p_moment_id` omitted when nil)
- `enum RecordEntry { case start, moment(prompt: LocalizedStringResource?) }`; `CaptureFlowView(entry:onMomentChanged:)`
- `enum KeepOutcome: Equatable { case kept(UUID), keptShareRefused(UUID, MomentSharing), keptShareUnchecked(UUID, MomentSharing), refused(String), unanswered }`; `@MainActor final class KeepFlow { func keep(_ payload: SaveMomentPayload, sharing: MomentSharing) async -> KeepOutcome? }` (`nil` while one is running)

- [ ] **Step 1: Failing rule tests**, cases of `apps/web/lib/sharing/{faces,save-words}.test.ts`: Me at start; people add up; Me, Connections and Public replace; the last person removed gives Me; from Connections a tap on a person picks them alone; three and four picked draw in full, five draw three and `more: 2`; folded: one, two and three in full, four draw two and `more: 2`; connections `[]` gives no person and no clover, `other` stays; connections `nil` (not read) keeps the clover; a picked person the server did not suggest is still drawn; a failed suggestion read gives the newest connections. Words in EN and FR for 0, 1, 2 and 8 people: "Garder pour moi", "Garder et montrer à Léa", "Garder et montrer à Léa et Tom", "Garder et montrer à 8 personnes", "Garder et rendre public".
- [ ] **Step 2:** Run → FAIL. Implement the rules. The four shapes are the paths of `apps/web/components/sharing/face-shapes.ts` (52 × 52), read by the app's SVG path parser. Commit `feat(ios): rules for who sees a moment`.
- [ ] **Step 3: Failing flow tests** (`KeepFlowTests`, fake stores): Me sends one `save_moment` and no audience call; Léa sends the save, then one audience call `{"p_audience":"people",…}`; a refused share gives `keptShareRefused`; no answer gives `keptShareUnchecked`; two `keep` calls at once send one save; `connection_not_found` drops the missing person from the pick, never widens it, asks again, and leaves Me when nobody is left. `AudienceChoiceTests`: photo not shared, no name, no words and Léa picked gives `nothingToShow`, one letter clears it; the first photo question must be answered before `isAnswered`; a blank name counts as none. Payload bodies equal, byte for byte after key sorting, the literals of `apps/web/lib/data/moment-payloads.test.ts`.
- [ ] **Step 4: Implement the pages.**
  - A picked photo uploads whole; "Crop" opens the existing editor on the kept source and replaces it. A restored photo has no source, so no "Crop".
  - The page takes a photo, a voice or a name. The "+1 karma" line under the words goes, as on the web.
  - Keyboard up: the photo shrinks beside the name, the faces fold into one line in `.safeAreaInset(edge: .bottom)`; when a photo answer is due, the button reads "And the photo?" and closes the keyboard on the question. No question opens while typing.
  - The onboarding prompt replaces the title only; `composerSaved` and `composerClosed` keep firing as today.
  - Restored after a kill: text, photo and voice come back, the pick at Me, no photo answer. The pick is never written to `CaptureDraftStore`.
  - Labels change everywhere: "Only me" → "Only you" / « Pour toi seulement »; the public level is "Public" with "Anyone with the link" beneath.
  - Closing with something entered: `.confirmationDialog` "Keep this moment?"; its keep button says who sees it.
- [ ] **Step 5: Bridge until Part 4.** After the save the cover closes on the moment in the Path (`showOnPath`), and "Save & make it a pebble" stays as the second button. A refused share shows an alert "Kept for you. Léa can't see it yet" with Retry; an unchecked one says so, without Retry.
- [ ] **Step 6:** Render the pages in EN and FR, light and dark, at the largest text and at iPhone SE width; compare each with its drawing on the canvas. Append to `docs/decisions/log.md`: the quick moment no longer parks a voice draft (supersedes that line of 2026-12-08). Lint, full suite, commit `feat(ios): a start page and one moment page`.

**Done when:** every entry of F1 reaches its page, and one button keeps a moment and shows it to whom it says.

---

### Task 4 (Part 4): The kept page (F4, F5, F12)

**Screens:** kept page (the object, who sees it, the doors "Who was there?", "Make it a pebble", "Add a voice", then "Done"); "Your photo" and "Your voice" (same page with name, date, words, faces, "Show to…"); upload failed, with Retry and Discard.

**RPCs:** `save_moment` (changed fields only), `set_moment_souls`, `set_moment_audience`.

**Files:**
- Create: `Features/Kept/{KeptPage,KeptModel,KeptDoor,KeptFieldsSaver,PendingShares,PendingShot}.swift`
- Modify: `Features/Capture/{CaptureFlowView,RecordEntry}.swift`, `Features/Home/HomeView.swift`, `Features/Path/PathView.swift`, `Services/SignedOutPurge.swift` (clears `PendingShares`)
- Delete: `Features/Home/Shortcuts/{MomentToast,CameraMomentCoordinator}.swift`, `chainsComplete`, the bridge of Task 3 Step 5, "Save & make it a pebble"
- Test: `Features/Kept/{KeptModelTests,KeptFieldsSaverTests,PendingSharesTests,PendingShotTests}.swift`

**Interfaces — Produces:**
- `RecordEntry` gains `.shot(UIImage, Date)`
- `enum KeptDoor: CaseIterable { case people, pebble, voice; static func open(for: MomentDetail) -> [KeptDoor] }`
- `KeptFieldsSaver { init(saved: MomentDetail, save: (SaveMomentPayload) async throws -> Void); func edited(name: String, words: String, happenedAt: Date); func flush() async -> Bool; static func payload(saved:name:words:happenedAt:) -> SaveMomentPayload? }`
- `@Observable final class PendingShares`: per moment, in memory: `sharing`, `.refused` or `.unchecked`, `names`
- `@Observable final class PendingShot`: `.sending, .failed, .kept(UUID)`; `retry()`, `discard()`

- [ ] **Step 1: Failing tests**, oracles `apps/web/lib/record/{kept,save-queue,pending-share}.test.ts`:
  - doors: all three on a bare moment; people noted hides "Who was there?"; a voice hides "Add a voice"; order fixed
  - `payload`: only changed keys plus `id`, the date included and compared at whole seconds (`aNewDateAloneIsSaved`, `openingTheCalendarSavesNothing`); `nil` when unchanged; `nil` when it would empty a moment with no photo and no voice
  - `flushWaitsForTheLastText`: typed during a write, `flush()` writes again, never an older text after a newer; a failed `flush()` returns `false` and keeps the text; `aDoorWaitsForFlush`, `doneWaitsForFlush`, `showWaitsForFlush`, `backgroundFlushes`
  - pending share: a refused one offers Retry; an unchecked one offers "Check again" and no Retry (`checkFindsItShared`, the line goes; `checkFindsItAtMe`, the line becomes the refused one with Retry; `checkFindsItDeleted`, the page closes; `checkFails`, the line stays); people gone are left out, never widened to connections; forgotten once the moment is seen shared
  - shot: a failed upload keeps the bytes, `retry()` reuses the same photo id, `discard()` goes through `discardUnused`; a recording under one second is thrown away
- [ ] **Step 2:** Run → FAIL. **Step 3: Implement.**
  - A shot or a stopped recording is kept at once, for the person alone, only when the moment page is empty. Once something is entered there, it is attached to the page.
  - The date uses `RecordWhenChip` and saves once, when its sheet closes, not at each turn of the wheel.
  - Kept at once, the recorder closes on stop: its review step (listen, redo, Keep) stays only for a recording attached to a page.
  - Doors open over the kept page and return to it; a finished pebble ends as today. "Done" closes to where the cover was opened.
  - "Make it a pebble" opens today's `CompleteFlowView` until Part 5.
  - The upload runs under `UIApplication.beginBackgroundTask`. After a kill nothing resumes: nothing was saved, no file is written to disk.
  - `.interactiveDismissDisabled` on every sheet with unsaved text.
- [ ] **Step 4:** Renders as in Task 3. Lint, full suite, commit `feat(ios): a kept moment offers what comes next`.

**Done when:** Keep, the camera and the voice all end on this page, and no typed word is lost by any way out.

---

### Task 5 (Part 5): The sentence (F17 to F23, F25 to F28)

**Screens:** four questions, one at a time (duration, polarity, emotions, domains); the "All" lists; then the ceremony and its rows, unchanged.

**RPCs:** `complete_pebble` with `emotion_ids`; `set_moment_souls` only for an old draft's people.

**Files:**
- Create: `Features/Sentence/{SentenceChoices,SentenceState,SentenceCopy,SentenceView,SentenceQuestion,AllEmotionsSheet,AllDomainsSheet}.swift`
- Modify: `Features/Complete/{CompleteFlowView,CompleteFlowModel,CompleteDraft,CompleteStep,CompleteStep+Copy,CompleteStepContent,CompletingContent}.swift`, `Services/CompleteDraftStore.swift`, `Features/Path/Models/CompletePebblePayload.swift`
- Delete: `Features/Complete/Steps/{CompleteValenceStep,CompleteEmotionStep,CompleteLifeStep}.swift`, `Features/Complete/RecentDomains.swift`, `Features/Souls/UsualSoulsStrip.swift`, `Features/Path/Valence/ValenceHelpSheet.swift`
- Test: `Features/Sentence/{SentenceChoicesTests,SentenceStateTests,SentenceCopyTests}.swift`, `Features/Complete/{CompleteDraftStoreTests,CompletePebblePayloadFromDraftTests}.swift`, `LocalizationTests.swift`

**Interfaces — Produces:**
- `enum SentenceChoices { static let emotionFamilies: [String: [String]]; static func tenEmotions(intensity: Int, positiveness: Int) -> [String]; static func tenDomains(withPeople: Bool) -> [String]; static func domainGroups(withPeople: Bool) -> [DomainGroup]; static func cells(_ ten: [String], picked: [String]) -> [String] }` (slugs; family order from `EmotionCategoryOrdering`)
- `CompleteDraft`: `intensity: Int?`, `positiveness: Int?`, `emotionIds: [UUID]` (main first, two at most), `domainIds` (three at most), `pendingSoulIds: [UUID]`
- `struct SentenceState { var question: Question; var draft: CompleteDraft; mutating func reduce(_ action: Action) }` with `Action { answer(duration), answer(polarity), toggle(emotion), toggle(domain), accept, back, open(Question), validate }`

- [ ] **Step 1: Failing test** `tenEmotionsMatchTheSharedTable`, `intensity/positiveness`, verbatim from the web plan's Task 10 and checked against this app's `EmotionCategoryOrdering`:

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

  Domains with people: friends family partner dating community hobbies travel work health selfcare. With nobody: work hobbies health selfcare fitness travel tasks identity friends family. Cells: a pick outside the ten takes the last unpicked cell, and no cell moves while picking. All 38 emotions and 18 domains have `sentence.*` forms in EN and FR equal to the spec's appendix; an unknown slug shows its name.
- [ ] **Step 2:** Run → FAIL. Implement the tables and the copy. Commit `feat(ios): the words and lists of the sentence`.
- [ ] **Step 3: Failing state tests**, oracles `apps/web/lib/record/{sentence,pending-people,complete-draft-store}.test.ts`: `untouchedSentenceStoresNothing`; `acceptStoresThePaleDefault` (my day, neutral, each alone); `polarityAloneSurvivesADraft`; `clearingTheMainPromotesTheSecond`; `aThirdEmotionIsRefused`; `threeDomainsInTheOrderTapped`; `backErasesNothing`; `changingAnAnswerKeepsThePicks`; `reopensOnTheFirstUnansweredQuestion`; `twoTapsOnSeeMyPebbleSendOneCall`; `aFailureKeepsTheSentence`; `threeMinusOneIsQuiet` (negative and my month). Payload: `"emotion_ids":["<main>","<second>"]`, no `emotion_id`. Draft file: the web's keys (`intensity`, `positiveness`, `emotion_ids`, `domain_ids`, `soul_ids`, `collection_ids`); an old file with `emotion_id` and `soul_ids` restores one emotion and pending people; four stored domains are cut to three; a file of another account is refused.
- [ ] **Step 4: Implement the screen.**
  - The question in the middle, its answers at the bottom. A tap settles 300 ms, then the question rises and fades and the next comes. A drag of 60 pt up accepts on questions 1 and 2 and opens the full list on 3 and 4; 60 pt down goes back; 20 pt, or sideways, does nothing; a drag that ends on an answer never picks it. Tapping the faded question goes back too. The three figures of question 1 are signs for a duration, not stones.
  - "All" opens the 38 emotions by family, with family shortcuts and a search ignoring case and accents, or the 18 domains in four groups with their descriptions, "My people" first when someone is noted. Validating the emotions goes to the domains; validating the domains returns to the sentence.
  - Emotions show the hint "one, or two if you like" until two are chosen; at two, the others fade. "Validate" ends questions 3 and 4, "See my pebble" the last.
  - Lists that could not be read: questions 1 and 2 work, 3 and 4 show Retry, one press reads both.
  - Back goes one question back and erases nothing. On question 1 it leaves the sentence, by the button only: a swipe down does nothing there. ✕ is beside Back on questions 2 to 4. Leaving never asks (F23): the draft is written on every way out, and when the app goes to the background.
  - An old draft's people are added with `set_moment_souls` when the sentence opens; if that fails they stay in the draft and are tried again before `complete_pebble`, which waits for them.
  - No stone, glyph or result colour before "See my pebble". The engine may warm up unseen.
  - VoiceOver: each question is a header and takes the focus when it comes; answers carry `.isSelected`; a change of question is announced. Reduce Motion cross-fades. At accessibility sizes the answers take one column and scroll, and the button stays pinned.
- [ ] **Step 5:** Renders as in Task 3, then on the simulator: create, kill, reopen, finish. Lint, full suite, commit `feat(ios): a pebble is one sentence`.

**Done when:** a pebble is made by four answers, "You started this" brings a half-made one back, and the birth of the stone plays as before.

---

### Task 6 (Part 6): Editing is the same sentence (F24)

**Screens:** "Edit pebble": the sentence written out, each answer opening its question, "Save" at the end. Collection and card stay on their own rows.

**RPCs:** `complete_pebble`, changed keys only plus the whole `emotion_ids`.

**Files:**
- Create: `Features/Sentence/WrittenSentence.swift`
- Modify: `Features/Path/{EditPebbleSheet,PebbleFormView}.swift`, `Features/Complete/CompleteDraft.swift` (prefill), `apps/ios/CLAUDE.md` (the "valence picker" clause of `Stone/Lit/` only, now untrue)
- Delete once nothing uses them: `Features/Path/{ValencePickerSheet,ValencePickerContent,EmotionPickerSheet,DomainPickerContent}.swift`, `Features/Path/Valence/ValenceArt.swift` and their tests and renders. `Stone/Lit/` stays for the blank stone and the ceremony.
- Test: `Moments/{CompleteDraftFromPebbleTests,CompletePebblePayloadEncodingTests}.swift`

- [ ] **Step 1: Failing tests:** `aPebbleFillsBothEmotions` (`secondary_emotion` second); `fourLegacyDomainsUntouchedAreKept` (no `domain_ids` key); `answeringDomainsAgainSendsAtMostThree`; `removingTheSecondSendsOne`; `editSendsNoSkin`; `anUnchangedPebbleCannotBeSaved`.
- [ ] **Step 2:** Run → FAIL. **Step 3: Implement.** No ceremony on Save. Swiping the sheet down with a change asks first. Karma is announced as today.
- [ ] **Step 4:** `grep` that no deleted type is referenced, `xcodegen generate`, lint, full suite, generic build, commit `feat(ios): edit a pebble with the same sentence`.

**Done when:** no screen of the app offers the fan or the old pickers, and a second emotion or a fourth old domain survives an edit that did not touch it.

---

### Task 7 (Part 7): Several photos (F6)

**Screens:** "Several" on the start page; review by day ("Secret by default at this step", "Keep all 6 for me"); progress; naming one by one (Skip, Next, Finish later); summary with names and Retry.

**RPCs:** `save_moment` per photo, then per named moment.

**Files:**
- Create: `Features/Batch/{BatchRules,BatchModel,BatchFlowView,BatchReviewPage,BatchNamingPage,BatchSummaryPage}.swift`
- Modify: `Features/Record/Steps/RecordPhotoStep.swift`, `Features/Capture/CaptureFlowView.swift`
- Test: `Features/Batch/{BatchRulesTests,BatchModelTests}.swift`

**Interfaces — Consumes:** `KeepOnce`, `discardUnused`. **Produces:** `enum BatchRules { static let max = 20; static func take(_:) -> (taken, left); static func byDay(_ items: [BatchItem], calendar: Calendar) -> [BatchDay] }`; `struct BatchItem: Identifiable { let id: UUID /* the photo's id */; var happenedAt: Date; var state: State; var momentId: UUID? }`

- [ ] **Step 1: Failing tests**, oracles `apps/web/lib/record/{batch,batch-run,batch-keeper}.test.ts`: 25 give 20 taken, 5 left; local days, oldest first; undated is now; at most two running at any instant; the third of six fails and five are kept, the third named; Retry reuses the photo id; a lost answer then Retry is one moment; an unreadable file fails alone; `anInterruptedBatchNamesWhatIsLeft` (uploads cancelled by the system end `.failed`, none stays `.sending`); achievements checked once.
- [ ] **Step 2:** Run → FAIL. **Step 3: Implement.** "Several" opens the system picker, `maxSelectionCount: 20`, matching images. One photo's bytes are decoded per running upload and released after its thumbnail, so memory stays flat. "Next" keeps the keyboard up. Leaving asks only while photos are leaving. The end closes to the Path on the latest moment.
- [ ] **Step 4:** Renders, then twenty real photos on the simulator with the memory gauge open. Lint, full suite, commit `feat(ios): keep several photos at once`.

**Done when:** twenty photos make twenty moments at their own dates, and one that failed is named and can be sent again without doubling.

---

### Task 8 (Part 8): The two questions (F15, F16)

**Screens:** under the row after noting someone: "Show this moment to Tom too?" (kept page and opened page); under the chooser: "Is Inès also your connection?" with "Yes, link" and "No"; in the chooser, "Add Inès and link" beside "Add Inès without linking".

**RPCs:** `set_moment_audience`, `link_soul`.

**Files:**
- Create: `Features/Connections/{ShowProposals,LinkProposals,LinkDeclineStore}.swift`, `Features/Souls/PeopleQuestionLine.swift`
- Modify: `Features/Souls/{WhoWasThereModel,WhoWasThereSheet,SoulChooser}.swift`, `Features/Kept/KeptPage.swift`, `Features/Path/Card/HeldCardPage.swift`, `Services/SignedOutPurge.swift`
- Test: `Features/Connections/{ShowProposalsTests,LinkProposalsTests,LinkDeclineStoreTests}.swift`

**Interfaces — Consumes:** `[SoulLink].match(name:among:)`, `ConnectionsService` links (PR #1935). **Produces:** `ShowProposals.list(added: [UUID], links: [SoulLink], sharing: MomentSharing) -> [ShowProposal]`; `ShowProposals.accept(_:sharing:hasPhoto:) -> Acceptance { share(MomentSharing), openSheet(picked: UUID), alreadySeen, notConnected }`; `LinkDeclineStore` (UserDefaults, per account, one entry per person and connection)

- [ ] **Step 1: Failing tests**, oracles `apps/web/lib/sharing/{proposals,link-declines}.test.ts`: at some people, Tom is added and the photo's answer stands; at Me without a photo, people `[Tom]`; at Me with a photo, `openSheet`; at Connections or Public, nothing; two people added are asked one at a time, in order; hidden while the keyboard, a sheet, the recorder or the page's own "Show to…" bar is up; sharing is read again before the write; "No" is remembered per pair and forgotten at sign-out; two connections with the same first name propose nothing; a refused link never loses the person or the choice.
- [ ] **Step 2:** Run → FAIL. **Step 3: Implement.** "Yes, link" offers Undo. Linking never shares. A failed "Show" uses `PendingShares`.
- [ ] **Step 4:** Renders, lint, full suite, commit `feat(ios): ask to show a moment to someone who was there`.

**Done when:** noting a linked person offers to show them the moment, and nothing is shown or linked without a tap that names them.

---

## Contract for Android

Android copies this section exactly. Against the "Open points against iOS" of the Android plan: point 3 replaces its guess 3, point 11 corrects its guess 14 (leaving the sentence never asks), points 7 and 8 replace the end of its guess 6; the other guesses are confirmed.

1. **Order.** People, retry rule, start and moment page, kept page, sentence, several photos, the two questions. iOS cuts the sentence in two (make, then edit); Android may keep one part. Android's last part also carries the person page's link, which iOS already has (#1935): there it copies iOS's strings.
2. **Order of steps.** Start page → moment page → kept page → its doors. A shot or a stopped recording skips the moment page and is kept at once, for the person alone, only when the moment page is empty; otherwise it is attached. The sentence: duration, polarity, emotions, domains. It never asks for people.
3. **Lost answer on a save.** The phone cannot choose the moment's id: `save_moment` answers `moment_not_found` to an `id` it does not know. Remember the unanswered payload. Before the next save, look for its moment by photo id, else voice id, else by name among the caller's own (`user_id` filtered), newest first. A match by name has the same trimmed name, the same `happened_at` to the second and the same words as the remembered payload, and no photo, no voice, no pebble, nobody noted, and is still at Me. Found: save onto it. Not found: save normally. Lookup failed: save nothing, say it could not be checked. The lookup needs a signed-in session: without one the server answers "no rows", which proves nothing. One save at a time per moment: the same one asked twice shares its answer, a different one is not sent. `23505` takes the same path. This closes the name-only double the web still allows. **The app killed during a save.** Before the save leaves, the draft is written to disk with the ids of its photo and voice and the payload being sent; that payload stays there until the save is answered, through later edits of the page, and a restored page looks for its moment as after any lost answer. **Saving onto the moment found** sends only what was changed on this phone since that attempt, so nothing added or changed from another device is removed or overwritten; with no memory of the attempt, nothing is removed or cleared. The trace covers every unanswered attempt, not only the last: it says what the server may hold. A phone that compares the page with several attempts counts only those that may have written the moment found: the ones that carried the photo or voice it was found by (for a match by name, the ones with exactly that content), and the unanswered updates sent onto that moment. An attempt without that photo or voice cannot have made it, and counting it would send an old photo back over a newer one. A photo or a voice removed on this phone is removed from the moment only if the moment still holds the very one this phone sent, checked by its id; one put there from another device stays. A new photo or voice chosen on this phone after the attempt is a change made here, so it is sent and wins. **Where it is kept:** a file on iOS, the system's saved state on Android; there, a crash in the foreground can bring back an older draft without its trace (known limit, Android only). **Known limit, both phones:** the lookup knows the moment only by the photo or voice the attempt sent. If that photo or voice was replaced, or the moment deleted, from another device before the retry, nothing is found and keeping the page makes a new moment. After a deletion its photo or voice may be empty, since the files are normally deleted too. **Second known limit, an attempt that lands after its own lookup:** attempt 1 gets no answer and its lookup finds nothing; the page is changed; attempt 2 never arrives; attempt 1 then lands, very late; keeping again finds that moment. Both phones then remove from it a photo or a voice removed on the phone. A changed name, words or date, and a replaced photo or voice, may be missing from it although the app says it is kept. Android keeps that rest as a limit; iOS closes it, because its trace keeps every unanswered attempt and sends any value on which they differ. What stays open on both: an attempt that lands after a LATER save was kept makes a second moment when nothing ties the two (a name alone, or photo and voice both changed). **Third known limit, iOS:** when the attempts that count differ from each other on a value, nothing tells which one the moment holds, so the page's value is sent and goes over a change made to it from another device meanwhile; for a photo replaced there, the old file may be gone already. **Fourth, both phones:** a change written from another device between the phone's read and its save can be overwritten; `save_moment` has no condition for it.
4. **Refusal or lost answer.** A server code is a refusal; its absence is a lost answer. After a lost answer no screen says "only you" or offers to share again until the moment has been read (point 8). An edit of a moment that got no answer is said that way too, and leaving after it makes the pages behind read again; so does discarding a page whose save got no answer. **Each failure is announced once to the screen reader,** where it happens; nothing is announced for a moment that is gone, since the page behind says it. A page that waits says for what, in one sentence shared by the page, its keep button and the question asked on closing.
5. **Ids.** One id per picked photo, per crop and per recording, reused by every attempt and after a restore. "Already exists" from Storage means uploaded, for each of a photo's two files. A file is deleted only on Discard or replacement, and only once a read, made with a signed-in session, shows no row uses it. If the read fails, it stays. A photo or a recording is locked while its save runs, so that closing the page cannot delete it. A photo that failed is sent again only by the account that took it.
6. **When a share is not restored.** The pick and the photo answer are never written to disk: a page restored after a kill is at Me, photo unanswered. A failed share is kept in memory only, and gone after a kill. The draft goes as soon as the save is answered, before the share is sent: cleared later, a kill in between brings a kept moment back as a draft. The photo answer given on a moment stays when its photo is replaced; a No is never undone by the app.
7. **Failed share.** Refused: "Kept for you. {name} can't see it yet" with Retry. People gone are left out; the level is never widened; nobody left means it stays with the person. **The button that shares names who will see it.** Every control that keeps a moment and shows it in the same tap, or shows a kept one, carries the audience in its own label ("Keep and show to Léa", "Keep and make public"), including the button of the question asked on leaving. The label and what is sent come from the same pick, read at the tap. A control that cannot name them keeps for the person alone, or is not offered. Three buttons keep their short word, because the audience is said right beside them: "Retry" after a refused share, under the line that names who cannot see it yet; "Save" in the sharing sheet, under the ticked choice; and the retry of a changed photo on a moment already shared, which shows it only to those who already see the moment and its photo. When the line above "Retry" is missing the name of someone picked, the first tap shares nothing: it reads the moment and the people again, and only the next tap shares. (Three people or more are counted by design; that is not a missing name.) Retry sends what was refused, with the photo answer given then: it never reads the usual answer again. ✕, Back, a sheet pulled down and the app leaving the screen never share. **A label never says fewer people than the truth.** A read begun before a share was sent, or before its answer, does not change the label; after a share that was saved the label is what was saved, even if the next read fails; after a lost answer no screen names an audience, the pebble's last page and the moment's own page included, until the moment has been read again. A read the app makes by itself settles this only by finding what was asked, since the share may still land; a read the person asks for settles it either way. A value kept in memory from an earlier read is not named when the newer read fails. A list of people that cannot name them all counts them. A new photo added to a shared moment is shown only to the audience named when the question was asked; if the moment now reaches more people, the photo stays private and the question is asked again. That question is made of existing words, on both phones: "Who can see it" / « Qui peut le voir » with the audience as the moment's page writes it, then "The photo too?" / « La photo aussi ? ». The kept page says what stays private while it names an audience, in the moment page's own sentence.
8. **Words that differ from the web, on both phones,** because an app has no "reload": "Your moment is kept, but we couldn't check who can see it." / « Ton moment est gardé, mais on n'a pas pu vérifier qui le voit. » with "Check again" / « Vérifier à nouveau »; and "We couldn't check that your moment was kept. Try again: it won't be kept twice." / « On n'a pas pu vérifier que ton moment a été gardé. Réessaie : il ne sera pas gardé deux fois. » "Check again" reads the moment. Now shared: the line goes, and the page says who sees it. Still at Me, or the one person to add still left out: the refused line of point 7, with Retry. Deleted: the page closes. The read fails: the line and its button stay.
9. **Wording keys.** Everything else is the web catalogue, verbatim: `sharing.{face,keep,show,kept,level,levelDetail,showTo}.*`, `sharing.{andPhoto,photoToo,photoYes,photoNo,alwaysPrivate,showsNothing,unheard*}`, `moment.people.*`, `record.{capture,kept,batch,sentence}.*`. The hint "one, or two if you like" shows until the second emotion is picked.
10. **Lists.** The nine emotion lists of Task 5 and both domain orders, by slug. An outside pick takes the last unpicked cell; cells do not move while picking. Forms are keyed by slug; an unknown slug shows its name.
11. **Sentence.** Pale defaults count only when accepted; an untouched sentence leaves no draft. Intensity and positiveness are stored separately. Two emotions, main first, sent as `emotion_ids`; clearing the main promotes the second. Three domains. 300 ms settle. Back erases nothing, and leaving never asks: the draft is kept. "Ask first" is for typed text not yet saved (moment page, kept page once its save has failed twice, edit). No stone before the end. "Edit moment" asks too, on Cancel and on the swipe down alike; a text that only gained or lost spaces at its ends is not a change, and nothing changed means no question.
12. **People and drafts.** `set_moment_souls` takes the whole set, so an old list can erase someone noted on another device. Read the moment's people just before each write, apply only what was changed on this phone (`changed`), and write nothing if that read fails. After a lost answer, settle first what that write did (`settled`), from the choice made here and not from the set sent, and send again even if the sets match. Until the moment has been read again, neither the chooser nor the sentence opens on the old people. Someone absent from a list was not taken off: only a tap, or `soul_not_owned` then a fresh list, takes them off. Drafts use the web's keys. An old draft's people are added to the moment's, never replacing them, and stay in the draft until written, also when the sentence was started before the draft could be read; someone taken off here leaves the draft too, whether or not the answer came back.
13. **Edit.** `emotion_ids` whole; `domain_ids` and `collection_ids` only when touched, so a fourth old domain survives. No ceremony. When a pebble is made, `collection_ids` is left out when none was chosen: an absent key keeps the collections of a pebble made meanwhile on another device, an empty list erases them (the web sends the empty list today, and should follow). A save sends only the answers that changed, and again those of a save that got no answer, even if they were put back since: the server may hold them. A pebble with four domains is shown whole. Just before writing, read the moment and compare its pebble with the one being edited: gone or replaced, nothing is written and the page says "This pebble no longer exists." / « Ce galet n'existe plus. ». The question asked on leaving says that nothing will be saved only when no save is unanswered.
14. **Kept page.** Doors in order: people, pebble, voice; an answered door is hidden. The photo and voice pages hold name, date and words. A text saves on leaving its field and on OK, the date when its picker closes, and all of them before any door, Done or Show, and when the app leaves the screen. Only what changed is sent. A failed save keeps the page and the text: the first Done or Back stays on it and says why, also while the moment is still being read. The next one tries the save again; if that fails too, it asks before leaving (point 11), so nobody is held on the page offline: "What you wrote on one moment isn't saved." / « Ce que tu as écrit sur un moment n'est pas enregistré. », then "Leave" / « Quitter » and "Keep editing" / « Continuer à modifier ». Leaving gives up that text and nothing else; the moment stays kept. Typing again starts over: the next tap stays once more. Done, like every other way on, waits while a share is being sent, so that a refusal is always seen. A voice that cannot be saved blocks Done until it is retried or removed; removing it works offline, and it stays on screen with both buttons for as long as it blocks, whatever a reload finds or fails to read. A recording that has stopped is kept, even if its sheet closes at that very moment.
15. **Several photos.** 20 at most, capped in code; two at a time; days of the phone's own time zone, oldest first; no date means now; achievements once per batch, after the last photo has landed; nothing resumes after a kill. One photo picked is an ordinary moment. Each photo keeps one id and one remembered attempt (point 3) through retries and naming; an unanswered save is tried once more at once, under the same id. Naming starts when the whole run is over, on the photos kept only. A text always carries the photo it was typed on: a late write or an autocorrection never lands on the next photo. Names are saved on Next, on Finish later and when the app leaves the screen; Skip puts back what was there. Failed photos and failed texts are retried all together, never one after the other, so the wait is one timeout. Leaving asks while photos are going, and when a text cannot be saved; after "Leave" no new photo starts, and those under way finish. A file is removed only when it is certain that no moment uses it, never after an unanswered save. The account is checked before the upload and again before the save. Done lands on the week of the latest moment. "Several" is refused, with the page's own line, while the page behind waits for a photo or a voice (being read, being sent, or failed), and this is checked again when the photos arrive: opening the batch would leave that photo or voice behind.
16. **The two questions.** "Show to Tom too?" waits while the keyboard, a sheet, the recorder or the page's "Show to…" bar is up; one person at a time, in the order added; never at Connections or Public. Two possible connections: no question. "No" is remembered on the phone, per account and pair, and forgotten at sign-out. "Show" reads the moment, its photo answer and the connections again just before writing, and adds that one person only; its Retry does the same, instead of sending what was refused (point 7), because the question names one person and must never bring back an older audience. Refused: "{name} can't see this moment yet" with Retry. No answer: point 8. At Only me with a photo, nothing is sent: the sharing sheet opens with the person picked. The pages wait for that share before letting go. A question ignores taps for half a second after it appears, so a double tap on the one before never answers it. Only "Who was there?" asks; people added through the sentence or the edit page are not asked about. **A link with no answer** is checked by reading the links again. If that read fails too, the page says that something went wrong and keeps the question; a "No" after it reads first, and if the link was made it shows it with Undo instead of storing the No. Undo removes only the link this tap made. Someone just added stays in the choice until the list has been read again, however fast Done is tapped.
17. **Gone.** The quick-moment sheet, Home's "Saved at… Name it", "Save & make it a pebble", the automatic crop, RECENT domains, the fan, the "+1 karma" line on the moment page, and the parking of a voice draft.

**iOS chrome that differs on purpose** (Android keeps its own):

- The photo grid is inside the start page (inline `PhotosPicker`). "Several" opens the system picker, which stops at 20 by itself, so iOS rarely shows "were left out".
- The camera is the system camera in a cover, with "Retake / Use Photo".
- Pages swap inside one full-screen cover, with Back and ✕ in the app's own bar. There is no edge-swipe back in it; sheets close by a swipe down, which asks first when something is unsaved.
- Lists and choosers are iOS sheets with detents; questions are `confirmationDialog`; failures are inline lines.
- Uploads get the short background time iOS grants; Android may do better with its own means, with the same result on screen.
- The keyboard's folded line sits in the bottom safe area.

## After the last part

- Pass on a real iPhone and on the smallest one we support, side by side with the canvas: French, large text, keyboard up on every screen with a field, VoiceOver through one whole creation. Writes on the maintainer's account only with their yes.
- Two real accounts: keep and show, a share refused, a link then "Show".
- Add "Lessons learned" here, the build-journal pebble, the logbook, and the Arkaik nodes for the new views (`metadata.product: app`).
- Decision log: the four product decisions are already there (2026-12-28). Add only point 3 of the contract, and the parking line of Task 3.

## Lessons learned

- **Silence is not a refusal.** Most defects found in review had one cause: a request without an answer was treated as a request that failed. Decide first what the server may hold, then what the screen may say. This applies to a save, a share, a delete, a link and an edit.
- **A call that takes a whole set can erase what another device wrote.** Read just before the write, apply only what was changed here, and write nothing when the read fails.
- **Every button that shows something names who will see it,** and the label and the request come from the same value, read at the tap.
- **One delay in a test is a guess.** A test that waited for one turn of the loop broke on CI once the code made one more read. Wait for the event itself, with a bound.
- **Two reviewers on the whole stack found what eight part reviews had not:** a door of part 7 that left behind a photo or a voice of part 3, and failures drawn but never spoken. Seams between parts need their own review.
- **Fixes found at the top of a stack are cheap to write there and dear to move down.** Rebuild the stack once, at the end, and check that the final tree is the same to the byte.
- **Append-only files conflict on every replay.** Write decision-log entries in the last commit, after the last replay.
