# Moment objects, choosing (part 2, stack 3 of 4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The app proposes a card model for every new pebble and saves it, the user confirms or changes it on a "Sa carte" screen right after the stone ceremony, the flow lands on the object, and any pebble's model can be changed later from the held card's menu.

**Architecture:** A pure proposal table on iOS picks a slug from the moment's content and domains; `MomentObjects.resolve` uses it, content only, for a stored model whose needs are no longer met. The Complete flow sends the proposal as `skin` in its `complete_pebble` call, then shows a picker as a second phase of its success step; a changed choice is a second `complete_pebble` call carrying only `moment_id` and `skin`. One `CardChoiceModel` and one `MomentCardPicker` view serve the flow and the held card's "Changer de carte".

**Tech Stack:** SwiftUI (iOS 17, `@Observable`), Swift Testing, `Localizable.xcstrings` (en, fr), `gh stack`. No migration.

**Spec:** `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md`, sections "The proposal", "Choosing", and the tolerant-reader rule in "The stored choice". Builds on `docs/superpowers/plans/2026-12-14-moment-objects-foundations.md` (stack 1) and assumes stack 2's five models are registered in `MomentObjects.all`.

## Status on 2026-12-17 (read first, overrides what follows)

- **The maintainer's calls are taken** (2026-12-17): the three stack 3 calls as recommended (Decisions 8, 7 and 10 as written: "Record another" skips "Sa carte"; `classic` offered last; the print waits for the skin save's reload). The "Sa carte" screen after the ceremony stays (he weighed landing straight on the object and chose the screen).
- **New rule, amended spec and decision log 2026-12-17:** a null skin, an unknown slug, or an unmet known slug draws **the proposal** (content only, no domains), never `classic`; only a stored `classic` draws `classic`. A moment with no pebble draws its proposal too, without the pebble's mark. Task 2 changes accordingly (below): `resolve` takes the proposal on all three branches, `drawsObject` is true for every moment except a stored `classic` with no photo, and `grains(for:)` counts the proposals' kinds (it no longer skips a nil skin). Stack 1's `seedKeepsTheModel` and any test pinning "nil → classic" are updated in the same task, not deleted.
- Decision 6's "drawn when the picker opened" is now the proposal for an old pebble opened from the menu: keeping it saves nothing, as written.
- **The iOS reference gate is retired** (#1781, main `93b2a1d86`): reference suites only render on demand (`PBBLS_RECORD_REFERENCES=1`, manual `ios-renders.yml`) and compare nothing. Ignore every `rebaseline-ios-screenshots` step below; render the picker locally and show the PNGs to the maintainer instead.
- #1751 is closed: file the stack's issue as Task 1 says.

## Status on 2026-12-16

- Stacks 1 and 2 are merged (main `4061bb59f`, decision log `bade9e7ad`). Checked against main: `MomentObjects.all` is `classic, instant, old-print, tag, telegram, cassette` (classic **first**, so `allowed(for:)` must move it last itself); `resolve`'s unmet branch still returns `ClassicObject` under the comment "Stack 3 replaces this fallback with the proposal"; the snapshot has `hasPhoto`, `photoPath`, `photoRatio`, `excerpt`, `hasVoice`; needs are as the proposal rules assume (`tag` takes a photo or none).
- Weight and battery (maintainer, 2026-12-10 and 2026-12-15, binding): the picker draws each option once at the Path width, memoised; nothing animates at rest; no bundled artwork; measure scroll cost of the row before calling it done.
- The simulator `iPhone 17 objects` does not exist. Create it, or use `iPhone 17 cards` (735E9F3D-0FE1-4AAE-9660-8EAED4EC844D) with `-derivedDataPath build/dd-cards`.
- CI compiles with Xcode 26.3, stricter than the local one: type every angle as `CGFloat` before `cos`/`sin`/`atan2`, and split long mixed arithmetic into typed locals.
- Open calls for the maintainer are listed in `docs/superpowers/plans/2026-12-16-moment-objects-handover.md`; do not build Decisions 7, 8 and 10 before they are answered.

## What stacks 1 and 2 give this plan

`pebbles.skin` on the wire; `MomentSummary.PebbleSummary.skin`, `MomentSummary.excerpt`, `MomentDetail.Pebble.skin`, `CompletePebblePayload.skin` (encoded only when non-nil); `MomentObject` (`slug`, `needs`, `aspect(for:)`, `init(snapshot:width:context:)`), `MomentObjectSnapshot` (built by `init(summary:ratio:)`, no domains), `MomentObjectNeeds.met(by:)`, `MomentObjectContext`, `MomentObjects.all` / `resolve(_:for:)`; `ClassicObject` plus `instant`, `old-print`, `tag`, `telegram`, `cassette`.

## Backend: no change

`complete_pebble` (`20261012090100_moments_split_writers.sql`, `skin` added by stack 1) requires `emotion_id`, `intensity`, `positiveness` and a non-empty `domain_ids` **only when it inserts** (`v_is_new`); on an update every key may be absent and absent means keep. The success step's collection and visibility rows already send `{moment_id, collection_ids}` and `{moment_id, visibility}` this way, and stack 1's harness proves `{moment_id, skin}` (`skinChanges`). The update ends by recomputing karma from counts and inserts a `pebble_enriched` event only when the total differs, so the skin call never re-awards the creation karma; it settles a pending enrichment delta exactly as a visibility edit does today. No trigger fires on `skin` (the only update trigger with a column list guards `hidden_at`/`hidden_by`). Achievements are client-fired (`AchievementsService.fireCheck`), so the skin call must not call it.

## Decisions

1. **Proposal is content first, domains second, and domains only where they are known.** At completion the flow passes the draft's domain slugs. On every read path (`resolve`'s unmet branch, the Path, the held card) domains are an empty set: `path_moments` carries none, and a detail-built and a summary-built card must resolve the same model (stack 1's `seedKeepsTheModel`). So a photo moment whose stored model became unmet reads as `instant`, never `old-print`.
2. **"Words" means `snapshot.excerpt != nil`**, the same predicate `MomentObjectNeeds.met(by:)` uses; the proposal and the needs never disagree.
3. **State model.** `CompleteStep` keeps its four cases (no dot, `counted` untouched). `CompleteFlowModel` gains `successPhase: SuccessPhase` (`.ceremony`, `.card`) and `cardChoice: CardChoiceModel?`, created in `succeed`. The phase only moves forward; `back()` and `advance()` stay no-ops on `.success`. The card's state lives in `CardChoiceModel`, never in `CompleteDraft` or its autosave.
4. **The picker's snapshot comes from the flow's own data, not a reload.** At the end of `complete()` the flow knows: name (`momentName`), date (`momentHappenedAt`), the words' text, the first photo's storage path and whether there is a voice (all three new, through `CompletingContent`), valence (`draft.valence` → intensity, positiveness), emotion (`draft.emotionId` → `EmotionRef` from `refs.emotions`), souls in draft order (`draft.soulIds` → `PathSoul(id:name:glyphId:)` from `refs.souls`), domains (`draft.domainIds` → slugs from `refs.domains`), visibility (`draft.visibility`), the glyph and pebble id (`CompletionResult`), and the photo ratio (`SnapAspectCache.ratio(for:)`, probed by the picker). It builds a `MomentSummary` from these and calls stack 1's `MomentObjectSnapshot(summary:ratio:)`, so there is one mapping. The excerpt uses the same Swift rule stack 1 applies in `MomentSummary(detail:)` (grep `excerpt` under `Features/Path/Models/`); never a second implementation. One exception: if the user saved words from the ceremony's "Add a few words" row, the flow reads `service.moment(id:)` once on entering `.card` and rebuilds the snapshot through `MomentSummary(detail:)`; the flow snapshot shows until it lands.
5. **The first call's skin.** `complete()` already reads the moment before the write (`karmaBeforeWrite`); that read now also returns the existing pebble's skin. Send the proposal when there is no pebble, when the pebble's skin is nil, or when the read failed (the flow only opens on a moment that was bare). Omit it when the pebble already has a skin.
6. **Saving rule for the picker:** save iff the confirmed slug differs from the slug drawn when the picker opened. In the flow that is the saved proposal (or the existing skin); from the menu it is `resolve(stored, for: snapshot).slug`. A stored model drawn as a proposal and kept is not saved (the tolerant reader keeps drawing it the same way).
7. **The row** offers `MomentObjects.allowed(for:)`: registered models whose needs the snapshot meets, in registry order, `classic` last (so a user can go back to today's card). The picker never offers an unmet model.
8. **The ceremony's Done** becomes "Continue" in place (existing key; the second label of the capsule is "Continue" too, so the morph is a no-op) and moves the flow to `.card`. "Record another" stays on the ceremony page and skips the card: the proposal is already saved.
9. **✕ on the card phase** keeps what is saved, drops an unsaved different selection, does not land, and returns to the origin, as ✕ does today. An in-flight save finishes and reloads the host.
10. **Landing.** `CompleteFlowView` gains `landing: CompleteLanding` (`.openOnPath`, `.stayOnHost`). After "C'est bon" succeeds: `dismiss()`, then for `.openOnPath` `nav.go(.path, intent: .openMoment(momentId))` (the quick save's route). Capture (`CaptureFlowView`, all three presenters) and Home's `completing` cover pass `.openOnPath`. `HeldCardPage` passes `.stayOnHost`: the card is already open and its print lands the card into the page; that print **is** the landing. To keep the print from swapping model mid-print, the print also waits for the reload that the skin save triggers (`HeldCardModel.isLoading`).
11. **The Path takes an intent while it is the current tab.** Capture opened from the Path's `+` lands while Path is selected and at its root, where `onAppear` does not re-fire and the completion's reload may already have landed. `TabNavigation` gains an observable `intentRevision: Int`, bumped by `go(_:intent:)` when it stores an intent, and `PathView` adds `.onChange(of: nav.intentRevision) { takeWeekIntent() }`.
12. **"Changer de carte"** is a held-card menu item for pebbles only, between "Edit pebble" and Delete, presenting the picker in a `.sheet` (`.large` detent). Its snapshot is `MomentObjectSnapshot(summary: MomentSummary(detail:), ratio:)`; no landing (the page reloads in place, no print).
13. **Accessibility.** The row is one adjustable element: label "Card", value the selected model's name, increment and decrement move the selection; thumbnails are hidden from VoiceOver. The large preview keeps the model's own full label. VoiceOver focus lands on the title when the card phase appears. Reduce Motion: the phase cross-fades with no movement, the selection swaps without animation, the row scrolls without animation.
14. **Model names** live in a slug-keyed table in this stack (`MomentObjectNames`), not on the protocol, so stacks 1 and 2 stay untouched.

## Copy (catalog keys are the English source, both columns filled)

| Key (en) | fr | Where |
|---|---|---|
| `Its card` | `Sa carte` | picker title |
| `Pick how this moment looks.` | `Choisissez l'allure de ce moment.` | picker subtitle |
| `Looks good` | `C'est bon` | picker button |
| `Try again` (exists) | `Réessayer` | button after a failure |
| `Couldn't save the card.` | `La carte n'a pas été enregistrée.` | error line |
| `Change card` | `Changer de carte` | menu item (icon `.postcard`) |
| `Card` | `Carte` | VoiceOver label of the row |
| `Classic` / `Instant` / `Old print` / `Tag` / `Telegram` / `Cassette` | `Classique` / `Instantané` / `Vieux tirage` / `Étiquette` / `Télégramme` / `Cassette` | model names, row and VoiceOver value |

## Parts (bottom to top)

`<issue>`: a new iOS issue `[Feat] iOS: choose a moment's card`, labels `feat`, `ios`, `ui`, milestone "M64 · New Path" (stack 1's #1743 is closed by its part D). File it and create each branch before its first commit.

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| A | `feat/<issue>-ios-object-proposal` | `feat(ios): propose a card model for a moment` | 1, 2 |
| B | `feat/<issue>-ios-object-save-proposal` | `feat(ios): save the proposed card model at completion` | 3 |
| C | `feat/<issue>-ios-object-picker` | `feat(ios): the card picker` | 4, 5 |
| D | `feat/<issue>-ios-object-card-step` | `feat(ios): choose the card after the stone ceremony` | 6, 7 |
| E | `feat/<issue>-ios-object-change-card` | `feat(ios): change a moment's card from its menu` | 8 |

## Global Constraints

- Proposal rules, verbatim: 1. voice and no photo → `cassette`; 2. no photo, words → `telegram`; 3. no photo, no words → `tag`; 4. photo: `old-print` when any domain is family, identity or spirituality; else `tag` when any is travel, hobbies or fitness; else `instant`. The `old-print` set is checked before the `tag` set.
- The proposal is always a model whose needs the moment meets; the picker only offers such models.
- Tolerant reader: nil or unknown slug draws `classic`; a known slug with unmet needs draws the proposal for current content, without saving.
- Not shown when editing a pebble (`EditPebbleSheet`); the choice is never part of `CompleteDraft` or its autosave.
- The second call carries exactly `moment_id` and `skin`; keeping the drawn model saves nothing.
- iOS 17 only, `@Observable`, Swift Testing, `os.Logger` on every failure path, `Color.pebbles` only, every string in `Localizable.xcstrings` with en and fr. Edit the catalog as text at alphabetical anchors, never a whole-file JSON rewrite.
- No refactor beyond what a task names. Android and web unchanged. Data safety: no change (say so in each PR body).
- Simulator `iPhone 17 objects`, `-derivedDataPath build/dd-objects` (never the shared "iPhone 17", never a global DerivedData wipe). Test command, from `apps/ios`: `xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=iPhone 17 objects' -derivedDataPath build/dd-objects -only-testing:PebblesTests/<Suite>`. Lint: `npm run lint --workspace=@pbbls/ios`.
- New and changed reference images are recorded on CI with the `rebaseline-ios-screenshots` label, one part at a time; local reference failures on untouched suites are not a signal.

## Review Focus

1. **Path's `+` → Save & make it a pebble → C'est bon, with Path already selected**: the held card opens on the new moment, even when the completion's reload landed before the intent. Pinned by `intentRevisionBumps` (Task 7) and the device pass.
2. **The held page's print after a changed choice**: the card prints in the chosen model, never the proposal swapping mid-print. Pinned by `isLoadingDuringFetch` (Task 7).
3. **A stale bare read** (a retried chain where the pebble already has a skin): the first call omits `skin`, the picker opens on the stored model. Pinned by `existingSkinIsKept` (Task 3).
4. **"C'est bon" pressed twice, or during a save**: one write, no second call. Pinned by `confirmIsSingleFlight` (Task 4).
5. **Words added from the ceremony's "Add a few words"** on a moment with no photo: the card phase offers `telegram` once the reread lands; the saved `tag` stays selected. Pinned by `wordsEditMarksContentStale` (Task 6).

---

### Task 1 (part A): The proposal table

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/MomentObjectProposal.swift`
- Test: `apps/ios/PebblesTests/Objects/MomentObjectProposalTests.swift`

**Interfaces:**
- Consumes: `MomentObjectSnapshot`, `MomentObjects.all`, `MomentObjectNeeds.met(by:)`.
- Produces: `enum MomentObjectProposal` with `static let oldPrintDomains: Set<String> = ["family", "identity", "spirituality"]`, `static let tagDomains: Set<String> = ["travel", "hobbies", "fitness"]`, `static func slug(hasPhoto: Bool, hasWords: Bool, hasVoice: Bool, domainSlugs: Set<String>) -> String`, `static func slug(for snapshot: MomentObjectSnapshot, domainSlugs: Set<String>) -> String` (photo = `snapshot.hasPhoto`, words = `snapshot.excerpt != nil`, voice = `snapshot.hasVoice`).

- [ ] **Step 1: Write the failing tests** (a `@Test(arguments:)` table over a `Row(photo, words, voice, domains, expected)`):
  - `table`: `(false,false,true,[])→"cassette"`, `(false,true,true,[])→"cassette"`, `(false,true,false,[])→"telegram"`, `(false,false,false,[])→"tag"`, `(false,true,false,["family"])→"telegram"` (domains never weigh without a photo), `(true,false,false,["family"])→"old-print"`, `(true,false,false,["identity"])→"old-print"`, `(true,false,false,["spirituality"])→"old-print"`, `(true,false,false,["travel"])→"tag"`, `(true,false,false,["hobbies"])→"tag"`, `(true,false,false,["fitness"])→"tag"`, `(true,false,false,["travel","family"])→"old-print"` (old-print set first), `(true,false,false,["work"])→"instant"`, `(true,false,false,[])→"instant"`, `(true,true,true,["friends"])→"instant"` (a voice with a photo is rule 4).
  - `proposalAlwaysMeetsNeeds`: for every combination of photo × words × voice × domain set in `[[], ["family"], ["travel"], ["work"]]`, `MomentObjects.all.first { $0.slug == proposal }` exists and its `needs.met(by: snapshot)` is true (snapshots from a `fixtureSnapshot(photo:words:voice:)` helper).
  - `snapshotOverloadAgrees`: `slug(for:domainSlugs:)` equals the flag overload for the same fixtures.
- [ ] **Step 2: Run, expect failure** (`-only-testing:PebblesTests/MomentObjectProposalTests`): "cannot find MomentObjectProposal".
- [ ] **Step 3: Implement** both functions in the rule order of the Global Constraints.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(ios): the card model proposal table`

### Task 2 (part A): Resolve, allowed, names

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Objects/MomentObjects.swift`
- Create: `apps/ios/Pebbles/Features/Path/Objects/MomentObjectNames.swift`
- Modify: `apps/ios/Pebbles/Resources/Localizable.xcstrings` (six names)
- Test: `apps/ios/PebblesTests/Objects/MomentObjectsTests.swift` (extend), `MomentObjectNamesTests.swift`

**Interfaces:**
- Produces: `MomentObjects.registered(_ slug: String) -> (any MomentObject.Type)?`; `MomentObjects.proposal(for: MomentObjectSnapshot, domainSlugs: Set<String>) -> any MomentObject.Type` (falls back to `ClassicObject` with a `logger.fault` if the slug is unregistered); `MomentObjects.allowed(for: MomentObjectSnapshot) -> [any MomentObject.Type]` (registry order, met needs only, `classic` last); `resolve(_:for:)`: nil, unknown and unmet → `proposal(for: snapshot, domainSlugs: [])`; stored `classic` → `ClassicObject` (amended 2026-12-17; the snapshot is now built for a nil slug too, so measure the Path's body cost). `drawsObject` and `grains(for:)` follow `resolve` with no nil short-cut. `enum MomentObjectNames { static func name(for slug: String) -> LocalizedStringResource }` (unknown slug → "Classic").

- [ ] **Step 1: Write the failing tests:**
  - `resolveUnmetGivesProposal`: stored `"instant"` on (no photo, words) → `telegram`; `"telegram"` on (photo) → `instant`; `"cassette"` on (no photo, no words, no voice) → `tag`; `"old-print"` on (no photo, voice) → `cassette`.
  - `resolveMetKeeps`: `"tag"` on (photo) → `tag`; `"cassette"` on (no photo, voice) → `cassette`.
  - `resolveNilAndUnknownDrawProposal` (amended 2026-12-17): nil and `"future-model"` → the content proposal on every fixture (photo → `instant`, words → `telegram`, voice → `cassette`, nothing → `tag`); a stored `"classic"` → `classic` on every fixture.
  - `bareMomentDrawsProposal`: a summary with no pebble resolves to its proposal and `drawsObject` is true; `drawsObject` is false only for a stored `classic` with no photo.
  - `grainsCountProposals`: a week of nil-skin moments yields the proposals' grains, not an empty set.
  - `allowedFiltersNeeds`: (photo, no words, no voice) → `["instant","old-print","tag","classic"]`; (no photo, words, no voice) → `["tag","telegram","classic"]`; (no photo, no words, voice) → `["tag","cassette","classic"]`; `classic` is last in each.
  - `everyRegisteredSlugHasAName`: for each `MomentObjects.all`, `String(localized: name(for:))` in `en` is non-empty and differs from the slug for all but `cassette`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement; add the six names to the catalog** (en and fr from the Copy table).
- [ ] **Step 4: Run `MomentObjectsTests`, `MomentObjectNamesTests`, `ClassicObjectTests` (stack 1's `seedKeepsTheModel` must still pass), expect PASS; lint.**
- [ ] **Step 5: Commit** — `feat(ios): an unmet card model reads as the proposal`

### Task 3 (part B): Save the proposal with the first call

**Files:**
- Create: `apps/ios/Pebbles/Features/Complete/CompletingContent.swift`, `apps/ios/Pebbles/Features/Complete/CompleteSkin.swift`
- Modify: `Features/Complete/CompleteFlowView.swift` (new `content` parameter; `karmaBeforeWrite` returns the existing skin too; `skin` on the payload), `Features/Capture/CaptureFlowView.swift`, `Features/Home/HomeView.swift`, `Features/Path/Card/HeldCardPage.swift` (pass `content`)
- Test: `apps/ios/PebblesTests/Features/Complete/CompleteSkinTests.swift`, `PebblesTests/Moments/CompletePebblePayloadEncodingTests.swift` (extend)

**Interfaces:**
- Produces: `struct CompletingContent: Equatable { let description: String?; let photoPath: String?; let hasVoice: Bool }` with `init(detail: MomentDetail)` (first snap's path, `detail.voice != nil`); `CompleteFlowView.content: CompletingContent` (required, no default, so every caller is forced). Capture builds it at save time from `model.draft.description`, `SaveMomentPayload.snaps(for: snaps?.formSnap, userId:).first?.storagePath` and `model.hasVoice`, stored on its `CompleteTarget`. `enum CompleteSkin { enum Existing: Equatable { case none, pebble(skin: String?), unknown }; static func firstCall(proposal: String, existing: Existing) -> String? }`. `CompleteFlowView` keeps the proposal it sent (or the existing skin) for Task 6 as `CompletionResult.skin: String?` (new field).

- [ ] **Step 1: Write the failing tests:**
  - `CompleteSkinTests.noPebbleSendsProposal`: `firstCall(proposal: "tag", existing: .none) == "tag"`.
  - `nilSkinSendsProposal`: `.pebble(skin: nil)` → `"tag"`.
  - `existingSkinIsKept`: `.pebble(skin: "instant")` → `nil`.
  - `failedReadSendsProposal`: `.unknown` → `"tag"`.
  - `contentFromDetail`: a fixture detail with two snaps and a voice → `photoPath` is the first snap's path, `hasVoice` true; a bare fixture → nil, false.
  - Payload encoding, `firstCallWithSkin`: `CompletePebblePayload(momentId:draft:)` with `skin = "old-print"` encodes the full completion keys plus `"skin": "old-print"`; `firstCallWithoutSkin`: with `skin = nil` the object has no `skin` key; `secondCallKeys`: `var p = CompletePebblePayload(momentId: id); p.skin = "telegram"` encodes exactly `Set(["moment_id","skin"])` with `"skin": "telegram"`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement.** In `complete()`: proposal = `MomentObjectProposal.slug(for:domainSlugs:)` on the flow snapshot of Decision 4 (build it through a `MomentSummary` helper `MomentSummary(completing: CompletingContent, name: String?, happenedAt: Date, draft: CompleteDraft, result: CompletionResult?, emotion: EmotionRef?, souls: [PathSoul], skin: String?)` in `CompletingContent.swift`; before the write `result` is nil and the pebble id is a placeholder; content flags are all the proposal reads). The pre-write read maps to `Existing`.
- [ ] **Step 4: Run the Complete and Moments suites, expect PASS; lint; build once** (`npm run build --workspace=@pbbls/ios`), since four callers change.
- [ ] **Step 5: Commit** — `feat(ios): save the proposed card model at completion`

### Task 4 (part C): The choice model

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/Choosing/CardChoiceModel.swift`
- Test: `apps/ios/PebblesTests/Objects/CardChoiceModelTests.swift`

**Interfaces:**
- Produces: `@Observable @MainActor final class CardChoiceModel` with `enum Phase: Equatable { case choosing, saving, failed, done }`; `init(momentId: UUID, snapshot: MomentObjectSnapshot, drawn: String, save: @escaping (CompletePebblePayload) async throws -> Void)`; `private(set) var snapshot`, `options: [String]` (slugs of `MomentObjects.allowed(for: snapshot)`), `selection: String`, `phase: Phase`; `func select(_ slug: String)` (ignored when not in `options` or while `.saving`); `func step(by offset: Int)` (VoiceOver adjust, clamped); `func replaceSnapshot(_ snapshot: MomentObjectSnapshot)` (keeps `selection` if still allowed, else `drawn`); `var needsSave: Bool { selection != drawn }`; `func confirm() async -> Bool` (true when the caller may leave).

- [ ] **Step 1: Write the failing tests** (a fake `save` that records payloads and can throw):
  - `startsOnDrawn`: `selection == drawn`, `phase == .choosing`.
  - `keepSavesNothing`: `confirm()` with no change returns true, records no payload, `phase == .done`.
  - `changeSavesSkinOnly`: `select("tag")` then `confirm()` records one payload equal to `CompletePebblePayload(momentId:)` with `skin = "tag"`; returns true; `phase == .done`.
  - `failureKeepsScreen`: a throwing save → returns false, `phase == .failed`, `selection == "tag"`; a second `confirm()` with a succeeding save → true (the retry).
  - `confirmIsSingleFlight`: two concurrent `confirm()` calls record one payload.
  - `selectIgnoresDisallowed`: `select("instant")` on a no-photo snapshot leaves `selection` unchanged.
  - `stepClamps`: `step(by: -1)` at index 0 stays; `step(by: 1)` moves to `options[1]`.
  - `replaceSnapshotAddsTelegram`: a (no photo, no words) model drawn `tag`, `replaceSnapshot` with words → `options` contains `"telegram"`, `selection == "tag"`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement**; log a failed save with `Logger(subsystem: "app.pbbls.ios", category: "card-choice")`.
- [ ] **Step 4: Run, expect PASS.**
- [ ] **Step 5: Commit** — `feat(ios): the card choice model`

### Task 5 (part C): The picker view and its references

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/Choosing/MomentCardPicker.swift`
- Modify: `apps/ios/Pebbles/Resources/Localizable.xcstrings` (title, subtitle, button, error, row label)
- Test: `apps/ios/PebblesTests/References/MomentCardPickerReferences.swift`

**Interfaces:**
- Consumes: `CardChoiceModel`, `MomentObjectContext`, `MomentObjectNames`, `SnapAspectCache`.
- Produces: `struct MomentCardPicker: View` with `init(model: CardChoiceModel, context: MomentObjectContext, onDone: @escaping () -> Void)`. Layout: title and subtitle; the selected model large at `CardLayout.cardWidth(available:)`; below, a horizontal row of every option drawn at the Path card width (the width stack 1's lab calls "Path width") with its name under it, the selection ringed in `Color.pebbles.primary`; one primary capsule ("Looks good", "Try again" after a failure, spinner while saving); the error line in `Color.pebbles.error`. It probes the photo's ratio in `.task(id: snapshot.photoPath)` and uses each model's `aspect(for:)` with the pending square until known, as the hosts do. Accessibility and Reduce Motion per Decision 13. `onDone` fires when `confirm()` returns true.

- [ ] **Step 1: Write the reference tests** (frozen model, photo from the fixture the `SpineCardReferences` suite uses, `ReferenceScheme.allCases` each): `pickerPhotoFamily` (photo, family → `old-print` selected; options instant, old-print, tag, classic), `pickerWords` (no photo, words → `telegram`), `pickerVoice` (no photo, voice → `cassette`), `pickerFailed` (words, `phase == .failed`: error line and "Try again"), `pickerLargeType` (words, `.accessibility2` Dynamic Type, light only).
- [ ] **Step 2: Run** `-only-testing:PebblesTests/MomentCardPickerReferences`: expect failures for missing references (recorded on CI).
- [ ] **Step 3: Implement the view and add the five strings** (Copy table).
- [ ] **Step 4: Run on the simulator** from a Debug entry in stack 1's moment object lab ("Picker", fixed snapshots): swipe and tap the row, VoiceOver adjust reads "Card, Telegram"; Reduce Motion on, the swap has no animation. Lint.
- [ ] **Step 5: Commit** — `feat(ios): the card picker`. Push, then add `rebaseline-ios-screenshots` to the PR and review the recorded images against boards f2, g6, h7, i5, l1.

### Task 6 (part D): The card phase of the success step

**Files:**
- Modify: `Features/Complete/CompleteFlowModel.swift`, `Features/Complete/CompleteFlowView.swift`, `Features/Complete/Steps/CompleteRicherStep.swift`
- Create: `apps/ios/Pebbles/Features/Complete/CompleteLanding.swift`
- Test: `apps/ios/PebblesTests/Features/Complete/CompleteFlowModelTests.swift` (extend), `PebblesTests/References/RecordFlowReferences.swift` (settled images change)

**Interfaces:**
- Consumes: `CardChoiceModel`, `MomentCardPicker`, `CompletionResult.skin`.
- Produces: `enum SuccessPhase { case ceremony, card }`; on `CompleteFlowModel`: `private(set) var successPhase: SuccessPhase`, `private(set) var cardChoice: CardChoiceModel?`, `private(set) var contentStale = false`, `func showCard()` (only from `.success` + `.ceremony` with a `cardChoice`), `func momentEdited()` (sets `contentStale`), `func exit(landing: CompleteLanding, momentId: UUID) -> CompleteExit`. `enum CompleteLanding { case openOnPath, stayOnHost }`; `enum CompleteExit: Equatable { case dismiss, dismissAndOpen(UUID) }`. `succeed(with:quiet:)` gains `cardChoice: CardChoiceModel`. `CompleteFlowView.landing: CompleteLanding = .openOnPath`. `CompleteRicherStep`'s capsule reads "Continue" at both labels and `onExit` now calls `model.showCard()`; its words sheet's `onSaved` also calls a new `onWordsAdded` → `model.momentEdited()`.

- [ ] **Step 1: Write the failing tests:**
  - `succeedStartsOnCeremony`: after `succeed`, `step == .success`, `successPhase == .ceremony`, `cardChoice != nil`.
  - `showCardMovesForward`: `showCard()` → `.card`; again → still `.card`; before `succeed` → stays `.ceremony`.
  - `noWayBackFromCard`: on `.card`, `back()` and `advance()` leave `step == .success`, `successPhase == .card`, no haptic recorded.
  - `cardIsNotDrafted`: `draftToAutosave` is equal before and after `cardChoice?.select(...)`.
  - `wordsEditMarksContentStale`: `momentEdited()` → `contentStale == true`.
  - `exitFromCaptureOpens`: `exit(landing: .openOnPath, momentId: id) == .dismissAndOpen(id)`; `exitFromHeldPageStays`: `.stayOnHost` → `.dismiss`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement.** `complete()` builds the `CardChoiceModel` after the write from `MomentSummary(completing:…, result:, skin: result.skin)` (Decision 4), `drawn: result.skin ?? proposal`, and hands it to `succeed`. The view shows `MomentCardPicker` when `successPhase == .card` (opacity transition), `CardChoiceModel(save:)` wraps `MomentsService.completePebble` and, on success, calls `onCompleted(momentId)` only (no karma notice, no achievement check, no `RecentDomains`, no autosave). On entering `.card` with `contentStale`, read `moment(id:)` once and `replaceSnapshot`. `onDone` → `exit(...)` → `dismiss()` then `nav.go(.path, intent: .openMoment(id))` for `.dismissAndOpen`. `HeldCardPage` passes `landing: .stayOnHost`.
- [ ] **Step 4: Run the Complete suites, expect PASS; run `RecordFlowReferences`: only the settled `richer*` images differ ("Done" → "Continue"). Lint; build.**
- [ ] **Step 5: Commit** — `feat(ios): choose the card after the stone ceremony`

### Task 7 (part D): Landing on the object

**Files:**
- Modify: `Features/Tabs/TabNavigation.swift`, `Features/Path/PathView.swift`, `Features/Path/Card/HeldCardModel.swift`, `Features/Path/Card/HeldCardPage.swift` (`printReady` adds `!model.isLoading`)
- Test: `apps/ios/PebblesTests/Features/Tabs/TabNavigationTests.swift` (extend), `apps/ios/PebblesTests/Card/HeldCardModelTests.swift` (extend)

**Interfaces:**
- Produces: `TabNavigation.intentRevision: Int` (`private(set)`, observed); `HeldCardModel.isLoading: Bool` (`private(set)`, true while the latest generation's fetch is in flight).

- [ ] **Step 1: Write the failing tests:**
  - `intentRevisionBumps`: `go(.path, intent: .openMoment(id))` with `selected == .path` increments `intentRevision` by 1 and `peekIntent(for: .path) == .openMoment(id)`; `go(.path)` without an intent leaves it unchanged.
  - `isLoadingDuringFetch`: inside a suspended fetch `isLoading == true`; after success `false`; after a throwing fetch `false`; with two overlapping loads, `false` only after the latest returns.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement**; `PathView` adds `.onChange(of: nav.intentRevision) { takeWeekIntent() }`.
- [ ] **Step 4: Run the Tabs and Card suites, expect PASS. On the simulator, signed in to a throwaway the maintainer provides:** from the Path's `+`, from Home's "New pebble" and from Home's pebble task, each ends on the held card of the new moment in the chosen model; from a bare moment's page, the print lands the card in the chosen model with no swap; ✕ on the card phase returns to the origin. Lint.
- [ ] **Step 5: Commit** — `feat(ios): land on the moment's card after choosing it`

### Task 8 (part E): "Changer de carte"

**Files:**
- Modify: `Features/Path/Card/HeldCardMenu.swift`, `Features/Path/Card/HeldCardPage.swift`, `Resources/Localizable.xcstrings` (`Change card`)
- Test: `apps/ios/PebblesTests/Card/HeldCardMenuTests.swift`

**Interfaces:**
- Produces: `HeldCardMenu.items(hasPebble:editMoment:editPebble:changeCard:delete:)`; `HeldCardPage` presents `MomentCardPicker` in a `.sheet` (`.presentationDetents([.large])`) with `CardChoiceModel(momentId:snapshot:drawn: MomentObjects.resolve(pebble.skin, for: snapshot).slug, save:)`; on save success `saved()` (reload in place, `MomentsRevision` bump); `onDone` dismisses the sheet.

- [ ] **Step 1: Update the tests:** `pebble`: titles `["Edit moment", "Edit pebble", "Change card", "Delete"]`, `isDestructive == [false, false, false, true]`, actions fire `["moment", "pebble", "card", "delete"]`; `bare`: unchanged `["Edit moment", "Delete"]`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement; add the string.** The voice stops when the sheet opens (add the sheet's flag to `VoicePlaybackStops.isLeaving`).
- [ ] **Step 4: Run `HeldCardMenuTests`, expect PASS. On the simulator: a classic pebble gets `tag` and the Path draws it after closing; choosing the drawn model closes without a write (no request in the log). Lint.**
- [ ] **Step 5: Commit** — `feat(ios): change a moment's card from its menu`

### Task 9: Submit the stack

- [ ] **Step 1:** `gh stack init` with the five branches in order; fix a lower part on its own branch (`gh stack down`, commit, `gh stack rebase --upstack`).
- [ ] **Step 2:** `gh stack submit --auto`; `gh pr edit` each: title from the Parts table, body `Part of #<issue>` (E: `Resolves #<issue>`), key files, the decisions it carries, `Data safety: no change`; labels and milestone from the issue after the maintainer confirms. No Kritik finding ids.
- [ ] **Step 3:** References: `rebaseline-ios-screenshots` on C, then on D, one at a time; review every recorded image.
- [ ] **Step 4:** Arkaik through `arkaik-mcp` (stop and say so if unavailable): add the "Its card" view (`metadata.product: app`) to the Complete flow after the stone ceremony and link it from the held card; move the stack's acceptances to `development`. Decision log: one entry, "A moment's card is proposed from content then domains at completion, and from content only on read paths." Build-journal pebble (`--size medium --valence highlight --collection iOS`).
- [ ] **Step 5:** Device pass on the maintainer's iPhone against the boards; merge only on the maintainer's explicit go (`gh stack merge --yes --squash`).
