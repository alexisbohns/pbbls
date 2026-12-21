# Android moment objects, stack 2 (Choosing) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every Android completion saves its proposed card model in the same `complete_pebble` call iOS sends; "Sa carte" follows the success step's main action and lets the user keep or change the model, then the flow lands on the moment's opened page; "Change card" in a pebble's ⋯ menu opens the same picker later.

**Architecture:** One pure part per concern, all on top of stack 1's registry. `PebbleCompletePayload` gains an optional `skin`; `CompleteSkin` (port of iOS `CompleteSkin.swift`) decides what the first call carries from the moment the flow already reads. `CardChoiceModel` (port of iOS `CardChoiceModel`) is a plain state machine with a `StateFlow`, owned by the host ViewModel; `MomentCardPicker` is a stateless composable over its state. The Complete flow adds a second phase to its success step (`SuccessPhase.CARD`), and the opened page adds a menu item and a stock Material 3 bottom sheet. Nothing is added to the schema.

**Tech Stack:** Kotlin, Jetpack Compose (BOM material3 1.5), Hilt, Navigation 3, kotlinx.serialization, kotlinx.coroutines test, JUnit 4 + Robolectric, Compose Preview Screenshot Testing (renders on demand), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md` ("The one place Android cannot mirror: Sa carte", "Stack 2 — Choosing", Constraints, Proof), bound by `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` § Choosing and the iOS plan `docs/superpowers/plans/2026-12-14-moment-objects-choosing.md` (its "Status on 2026-12-17" overrides its body; Decisions 3–13 are the behaviour reference). iOS code on `main`: `apps/ios/Pebbles/Features/Complete/CompleteSkin.swift`, `CompletingContent.swift`, `CompleteLanding.swift`, `CompleteFlowView.swift`, `Features/Path/Objects/Choosing/CardChoiceModel.swift`, `MomentCardPicker.swift`, `Objects/MomentObjectNames.swift`, `Features/Path/Card/HeldCardMenu.swift`; tests `apps/ios/PebblesTests/Features/Complete/CompleteSkinTests.swift`, `PebblesTests/Moments/CompletePebblePayloadEncodingTests.swift`, `PebblesTests/Objects/CardChoiceModelTests.swift`, `MomentObjectNamesTests.swift`, `PebblesTests/Card/HeldCardMenuTests.swift`.

**Builds on stack 1** (`docs/superpowers/plans/2026-12-20-android-moment-objects-stack1-objects.md`). Its code may land while this stack is built: trust its Interfaces blocks, and use these names exactly:
- `core/model`: `PathPebble.skin`, `MomentPebble.skin: String?`, `MomentExcerpt.make(description: String?): String?`.
- `features/path/objects/logic`: `MomentObjectSnapshot` (data class: `momentId`, `pebbleId`, `name`, `happenedAt: Instant`, `photoPath`, `photoRatio: Float?`, `excerpt`, `hasVoice`, `intensity`, `positiveness`, `emotion`, `glyph`, `souls`; `hasPhoto`, `hasPebble`, `valence`; `withRatio(ratio: Float?)`; `MomentObjectSnapshot.from(detail: MomentDetail, ratio: Float?)`, `from(moment: PathMoment, ratio: Float?)`), `MomentObjectSpec(slug, @StringRes displayName, needs, grains, wearsCardShell)`, `MomentObjects` (`CLASSIC`, `INSTANT`, `OLD_PRINT`, `TAG`, `TELEGRAM`, `CASSETTE`, `all`, `resolve(slug: String?, snapshot: MomentObjectSnapshot, among = all): MomentObjectSpec`, `registered(slug): MomentObjectSpec?`, `proposal(snapshot, domainSlugs): MomentObjectSpec`, `allowed(snapshot): List<MomentObjectSpec>` (needs met, registry order, classic last)), `MomentObjectProposal.slug(snapshot: MomentObjectSnapshot, domainSlugs: Set<String>): String`.
- `features/path/objects`: `MomentObject` (`spec`, `aspect(snapshot): Float`, `@Composable Draw(snapshot, width: Dp, context: MomentObjectContext, modifier: Modifier)`), `MomentObjectContext(palette, soulsById, soulOrder, namedInFull, form: MomentObjectForm, markLanding, photos)`, `MomentObjectForm { PATH, OPENED }`, `MomentObjectDrawings.of(spec): MomentObject?`, `ObjectSizes.pathWidth(aspect: Float, intensity: Int, column: Float, slug: String = ""): Float`, `ObjectSizes.openedWidth(available: Dp): Dp`; `ClassicObject` is drawn inside the host's `SpineCardShell` (`wearsCardShell`).
- Test helpers: `ObjectSnapshots.snapshot(photo: Boolean, words: Boolean, voice: Boolean, pebble: Boolean = true, intensity: Int = 2, positiveness: Int = 1, ratio: Float? = …)` (photo path `"owner/moment/photo.jpg"`, excerpt `"A few words."`); debug `ObjectFixtures` (`photo(Photo.*)`, `noPhotoWords()`, `noPhotoVoice()`, `context(snapshot, form)`), `ObjectLabActivity`.
- If a stack 1 name differs in the tree when you get there, the tree wins: use it, and say so in your report.

## Parts of this stack (bottom to top)

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1744-android-choosing-proposal` | `feat(android): save the proposed card model at completion` | 1, 2 |
| 2 | `feat/1744-android-choosing-picker` | `feat(android): the card picker` | 3, 4 |
| 3 | `feat/1744-android-choosing-card-step` | `feat(android): choose the card after the success step` | 5, 6 |
| 4 | `feat/1744-android-choosing-change-card` | `feat(android): change a pebble's card from its menu` | 7 |
| — | (on part 4) | | 8 (stack end) |

Part 1 is the cross-surface contract alone (the payload and what the first call carries), reviewable against iOS's tests with no UI. Part 2 is the picker as a unit (state machine + stateless view), hosted only in the debug lab. Part 3 puts it in the Complete flow (state, then screen and navigation). Part 4 is the second host. Part 1 branches from the tip of stack 1 (`feat/1744-android-objects-cassette`, or the base the coordinator names); each later part from the tip of the part below. Every branch carries `-android`. Issue #1744, milestone M64 · New Path.

## Global Constraints

- **The wire is iOS's, byte for byte as a JSON object.** First call: the full completion keys plus `"skin"` when one is sent; a different choice: exactly `{"moment_id", "skin"}`; keeping the drawn model: no call. `skin` is omitted (never `null`) when not sent (`MomentWireJson`'s `explicitNulls = false`). Edit pebble never sends `skin` (stack 1's test stays green).
- **What the first call carries** (iOS Decision 5, spec "Stack 2"): the proposal **with the pebble's domains** (`MomentObjectProposal.slug(snapshot, domainSlugs)`), unless the moment's pebble already has a skin (then omitted, the stored one kept). Proposal rules are stack 1's and are never re-implemented here.
- **Slugs come from the registry, never literals** in `src/main` (decision log 2026-12-16): use `MomentObjects.X.slug` or a slug read from data.
- **"Sa carte" placement (spec, decided 2026-12-20):** after the success step's main action, as a further phase of that step: no progress dot, no way back into the questions. "Record another" skips it. Shown on every completion (from capture, Home, or a bare moment's page), never on Edit pebble, never part of the Complete autosave (`CompleteSnapshot`).
- **Saving rule (iOS Decision 6):** save iff the confirmed slug differs from the slug drawn when the picker opened, and `drawn` is always `MomentObjects.resolve(stored, snapshot).slug`. A failure keeps the screen, the selection and a "Try again" button. The skin call fires no achievement check, no karma notice, no recent-domains write and no autosave.
- **The row** offers `MomentObjects.allowed(snapshot)` exactly (met needs, registry order, `classic` last); an unmet model is never selectable.
- **Leaving:** ✕ or back on "Sa carte" closes the flow as today (the proposal is already saved), without landing. While a skin save is in flight, ✕, back and sheet dismissal are ignored, so a host's reload always follows the save (this is how Android meets "the print waits for the skin save's reload"). After "Looks good" succeeds, the flow lands: a flow opened from a moment's own page pops back to it (that page is the moment's opened page and its resume reload prints the pebble); every other origin opens the moment's page through the quick save's navigation (`Navigator.landOnMoment`).
- **Copy, from iOS's `Localizable.xcstrings`** (en / fr), new keys in `res/values/strings.xml` and `res/values-fr/strings.xml` (apostrophes escaped `\'`), `LocalizationParityTest` green:
  `path_objects_its_card` Its card / Sa carte · `path_objects_pick_subtitle` Pick how this moment looks. / Choisissez l'allure de ce moment. · `path_objects_looks_good` Looks good / C'est bon · `path_objects_card_save_error` Couldn't save the card. / La carte n'a pas été enregistrée. · `path_objects_change_card` Change card / Changer de carte · `path_objects_card_row` Card / Carte · picker names `path_objects_pick_classic` Classic / Classique, `path_objects_pick_instant` Instant / Instantané, `path_objects_pick_old_print` Old print / Vieux tirage, `path_objects_pick_tag` Tag / Étiquette, `path_objects_pick_telegram` Telegram / Télégramme, `path_objects_pick_cassette` Cassette / Cassette. "Try again" reuses `action_retry` (Try again / Réessayer); ✕ reuses `action_close`. The picker names are not stack 1's `displayName`s (those are the objects' TalkBack names, e.g. "Card", "Instant print"); both tables exist, as on iOS.
- **Controls are stock Material 3** (spec: "the picker's button, menus, dialogs stay stock"): `Button`, `IconButton`, `DropdownMenuItem`, `ModalBottomSheet`, `LazyRow`. Only the objects are hand-drawn (stack 1).
- **Weight and battery:** each option drawn once at the Path width and scaled into its slot; a selection change redraws the ring, not the objects (stable, `@Immutable` inputs, keyed `LazyRow` items); nothing animates at rest; Reduce Motion (`rememberReduceMotion()`) cuts the preview's crossfade and the row's animated scroll.
- **Android conventions** (`apps/android/CLAUDE.md`): writes in `viewModelScope`, a write that must finish once sent inside `withContext(NonCancellable)`; one-shot effects through `UiEffects`; `runCatchingCancellable`, never a bare catch; `android.util.Log` with a tag on every failure path (`"card-choice"` for the picker's save); everything here lives under `features/path/` (one feature) and `core/model`; Konsist and `ThemeLiteralsTest` stay green (no colour, corner or font-size literals: colours from `MaterialTheme.colorScheme`, sizes from `MaterialTheme.typography` / `Spacing`).
- No refactor beyond what a task names. Data safety: no change (each PR body says `Data safety: no change`). No Kritik finding id and no `## Lab Note` in any PR body.
- Commits: conventional, lowercase, scope `android`, every message ending with the line `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Commit or push only when the coordinator says so; never merge.

**Gates** (every task, from the repo root; `ANDROID_HOME` must be exported or the scripts silently no-op):

```bash
export ANDROID_HOME=$HOME/Library/Android/sdk
(cd apps/android && ./gradlew :app:testDebugUnitTest --tests '<the task’s test classes>')   # the task's own tests
npm run lint --workspace=@pbbls/android      # ktlintCheck
npm run test --workspace=@pbbls/android      # testDebugUnitTest (includes Konsist, ThemeLiteralsTest, LocalizationParityTest)
npm run build --workspace=@pbbls/android     # assembleDebug
(cd apps/android && ./gradlew lint compileDebugScreenshotTestKotlin)   # Android Lint gate + previews compile (CI runs both)
```

Expected: every command exits 0; `./gradlew lint` reports no new finding (never `updateLintBaseline` to hide one you introduced; a string left unused after a relabel is a finding: delete it). For a device or emulator run, copy `apps/android/secrets.properties` from the main checkout into the worktree first (gitignored; the APK crashes at launch without it).

## Review Focus

1. **Back or ✕ pressed while the changed card is saving**, then the page below reloads: it must find the chosen skin, never the proposal. Pinned by `back and close wait for the card's save` (Task 5).
2. **The moment read failed when the flow opened** (offline for a beat): the first call must not invent a skin; it sends none (the Path then draws the content proposal) and "Sa carte" still opens from the post-write read. Pinned by `a failed moment read sends no skin, and the card still reads after the write` (Task 2) and `the card opens from the read after the write` (Task 5).
3. **Words added from the end screen's "Add a few words", then Continue**: "Sa carte" offers `telegram`, and the selection the user had is kept. Pinned by `words added on the end screen reach the card` (Task 5).
4. **"Looks good" tapped twice, or during a save**: one write. Pinned by `a confirm while one is in flight makes no second call` (Task 3) and `Looks good twice writes once` (Task 5).
5. **A photo moment whose ratio is not cached yet**: "Sa carte" opens at once on the pending square and the probed ratio settles it without moving the selection. Pinned by `the probed ratio reaches the card without moving the selection` (Task 5).

---

## Part 1 — proposal (`feat/1744-android-choosing-proposal`)

### Task 1: `skin` on the payload, tested against iOS's payloads

**Files:**
- Modify: `apps/android/app/src/main/kotlin/app/pbbls/android/core/model/MomentPayloads.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/core/model/CompletePebbleSkinPayloadTest.kt` (new)

**Interfaces:**
- Consumes: `MomentWireJson`, `PebbleCompletePayload.from(momentId, answers)`.
- Produces:
  - `PebbleCompletePayload.skin: String? = null` — the **last** constructor property, JSON key `skin`, so every positional call site keeps compiling. KDoc: "A card model's slug from `MomentObjects`; absent means keep (iOS `CompletePebblePayload.skin`)."
  - `companion fun skinOnly(momentId: String, skin: String): PebbleCompletePayload` — `PebbleCompletePayload(momentId, skin = skin)`: the picker's second call.
  - `from` and `edit` are unchanged (neither sends `skin`; the flow adds it with `copy(skin = …)`).

- [ ] **Step 1: Write the failing tests** (`CompletePebbleSkinPayloadTest`, ports of iOS `CompletePebblePayloadEncodingTests` verbatim; compare parsed `JsonElement`s, as `MomentPayloadEncodingTest` does):
  - `the first call with a skin is the full completion plus the skin`: `PebbleCompletePayload.from("0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b", PebbleAnswers(valence = Valence.HIGHLIGHT_MEDIUM, emotionId = "22222222-2222-4222-8222-222222222222", domainIds = listOf("33333333-3333-4333-8333-333333333333"))).copy(skin = "old-print")` encodes to exactly the object iOS sends for the same draft:
    `{"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b","emotion_id":"22222222-2222-4222-8222-222222222222","intensity":2,"positiveness":1,"visibility":"secret","domain_ids":["33333333-3333-4333-8333-333333333333"],"soul_ids":[],"collection_ids":[],"skin":"old-print"}`; and its key set is `{moment_id, emotion_id, intensity, positiveness, visibility, domain_ids, soul_ids, collection_ids, skin}`.
  - `the first call without a skin has no skin key`: the same payload without `copy` has `skin == null`, no `"skin"` key, and an `"emotion_id"` key.
  - `the second call is exactly moment_id and skin`: `skinOnly("0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b", "telegram")` encodes to `{"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b","skin":"telegram"}`.
  - `moment_id alone is every other key omitted`: `PebbleCompletePayload("0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b")` encodes to `{"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b"}`.
- [ ] **Step 2: Run, expect failure:** `(cd apps/android && ./gradlew :app:testDebugUnitTest --tests 'app.pbbls.android.core.model.CompletePebbleSkinPayloadTest')` → unresolved `skin` / `skinOnly`.
- [ ] **Step 3: Implement** the property and the factory in `MomentPayloads.kt`; extend the class KDoc's key list with `skin`.
- [ ] **Step 4: Run the task's tests, then the gates.** Stack 1's `complete_pebble never sends a skin` (`MomentPayloadEncodingTest`) stays green. PASS.
- [ ] **Step 5: Commit**
  ```bash
  git add apps/android/app/src/main/kotlin/app/pbbls/android/core/model/MomentPayloads.kt apps/android/app/src/test/kotlin/app/pbbls/android/core/model/CompletePebbleSkinPayloadTest.kt
  git commit -m "feat(android): complete_pebble can carry a card model

  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
  ```

### Task 2: The Complete flow sends the proposal

**Files:**
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/complete/CompleteSkin.kt`
- Modify: `features/path/complete/CompleteFlowViewModel.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/complete/CompleteSkinTest.kt` (new); `features/path/complete/CompleteFlowViewModelTest.kt` (extend, and update one expectation)

**Interfaces:**
- Consumes: Task 1's `skin`; stack 1's `MomentObjectSnapshot.from(detail, ratio)`, `MomentObjectProposal.slug(snapshot, domainSlugs)`; `ReferenceDataServicing.domains` (`Domain.id`, `Domain.slug`).
- Produces:
  ```kotlin
  /** Port of iOS CompleteSkin: what the first complete_pebble carries, and what the pebble holds after it. */
  object CompleteSkin {
      sealed interface Existing {
          data object None : Existing                          // the read found no pebble
          data class Pebble(val skin: String?) : Existing      // a pebble, with its stored skin
          data object Unknown : Existing                       // the read failed
      }
      fun firstCall(proposal: String, existing: Existing): String?   // null (omit, keep) only for Pebble(skin != null)
      fun kept(proposal: String, existing: Existing): String         // Pebble(skin != null) → that skin; else proposal
      fun existing(detail: MomentDetail?): Existing                  // null → Unknown; pebble null → None; else Pebble(pebble.skin)
      fun domainSlugs(domainIds: List<String>, domains: List<Domain>): Set<String>   // ids not in domains are skipped
      fun proposal(detail: MomentDetail, domainSlugs: Set<String>): String           // MomentObjectProposal.slug(MomentObjectSnapshot.from(detail, null), domainSlugs)
  }
  ```
  `CompleteFlowViewModel` keeps the moment its `start` read when it is bare (`private var before: MomentDetail?`) and, in `complete()` after `momentLoad?.join()` and the `isFinishedElsewhere` check: `val read = before ?: runCatchingCancellable { reads.loadMoment(id) }.onFailure { Log.w(TAG, …) }.getOrNull()` (one retry, inside the existing `NonCancellable` block); `existing = CompleteSkin.existing(read)`; `proposal = read?.let { CompleteSkin.proposal(it, CompleteSkin.domainSlugs(answers.domainIds, refs.domains)) }`; the write is `PebbleCompletePayload.from(id, answers).copy(skin = proposal?.let { CompleteSkin.firstCall(it, existing) })`. It keeps `proposal` and `existing` for Task 5 (`private var sentProposal: String?`, `private var sentExisting: CompleteSkin.Existing`). No `CompletingContent` port: Android's flow already reads the moment when it opens, so the content comes from that read (Android's divergence from iOS's host-passed content, said in the part's PR body).

- [ ] **Step 1: Write the failing tests.**
  - `CompleteSkinTest` (JVM), iOS `CompleteSkinTests` verbatim:
    - `no pebble on the moment: the first call sends the proposal`: `firstCall("tag", None) == "tag"`.
    - `a pebble with no skin: the first call sends the proposal`: `firstCall("tag", Pebble(null)) == "tag"`.
    - `a pebble that already has a skin: the first call omits it`: `firstCall("tag", Pebble("instant")) == null`; `kept("tag", Pebble("instant")) == "instant"`.
    - `a failed pre-write read: the first call sends the proposal`: `firstCall("tag", Unknown) == "tag"`; `kept("tag", Unknown) == "tag"`.
    - `the content a detail gives: the first snap and the voice` (iOS `contentFromDetail`, payload verbatim, decoded with `Json { ignoreUnknownKeys = true }`): the detail `{"id":"da733068-331e-4152-b382-551fe60f1328","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Voice note on the train","description":"On the train home.","happened_at":"2026-12-08T08:15:00+00:00","hidden_at":null,"created_at":"2026-12-08T00:36:37.075622+00:00","updated_at":"2026-12-08T00:36:37.075622+00:00","snaps":[{"id": "11111111-1111-4111-8111-111111111111", "sort_order": 0, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111"},{"id": "22222222-2222-4222-8222-222222222222", "sort_order": 1, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/22222222-2222-4222-8222-222222222222"}],"pebble":null,"voice":{"id": "02886352-41ed-44fd-85d9-4211eefaffa3", "duration_ms": 42000, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"}}` gives `MomentObjectSnapshot.from(it, null)` with `photoPath == "6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111"`, `hasVoice`, `excerpt == "On the train home."`; `proposal(it, setOf("family")) == "old-print"`; `existing(it) == None`.
    - `the flow's content feeds the proposal` (iOS `flowSummaryProposes`): `UiFixtures.momentDetail(pebble = null, description = "  ", voice = <any VoiceNote fixture>)` → `proposal(·, emptySet()) == "cassette"`; with `description = "Rain."` and one snap → `proposal(·, setOf("family")) == "old-print"`, `proposal(·, setOf("travel")) == "tag"`, `proposal(·, emptySet()) == "instant"`.
    - `existing`: `existing(null) == Unknown`; a detail whose pebble has `skin = "tag"` → `Pebble("tag")`; `skin = null` → `Pebble(null)`.
    - `domainSlugs`: ids `["d-2", "d-9"]` over domains `d-1 family`, `d-2 travel` → `setOf("travel")`.
  - `CompleteFlowViewModelTest`:
    - **Update** `completing sends every key, clears the autosave, reads karma and glyph, then checks achievements once`: the expected payload gains `skin = "tag"` (`m-1` has no photo, words or voice): `PebbleCompletePayload("m-1", "e-1", 2, -1, Visibility.SECRET, listOf("d-1"), emptyList(), emptyList(), skin = "tag")`. Change nothing else in it.
    - `a completion sends the proposal with the pebble's domains`: `m-1` given one snap (`MomentSnap(id = "s-1", storagePath = "user-1/s-1", sortOrder = 0)`), `refs.domains = listOf(Domain("d-1", "family", "Family", "Family"))`, answers with `d-1` → `write.completed.single().skin == "old-print"`.
    - **Review Focus 2**, `a failed moment read sends no skin, and the card still reads after the write`: `read.moments = emptyMap()` before `start`, so `start`'s read and the retry in `complete()` both throw → `write.completed.single().skin == null`, the flow still reaches `SUCCESS`. (Task 5 extends this test: it sets `write.gate`, and once the write is parked puts `m-1` back in `read.moments` before opening the gate, so the post-write read succeeds.)
    - `a retried read after a failed start still proposes`: `read.failNext = IOException()` before `start` (fires once), so `start`'s read fails and the retry succeeds → `skin == "tag"`, and `read.loadedMomentIds` holds `m-1` twice before the write.
- [ ] **Step 2: Run, expect failure:** `--tests 'app.pbbls.android.features.path.complete.*'`.
- [ ] **Step 3: Implement** `CompleteSkin.kt` and the ViewModel change. Nothing about the success screen changes in this task.
- [ ] **Step 4: Run the task's tests, then the gates.** The app UI test `ui/CompleteFlowTest` stays green (it reads payload fields, not whole payloads). PASS.
- [ ] **Step 5: Commit** `feat(android): send the proposed card model with the first completion` (+ the Co-Authored-By line).

---

## Part 2 — picker (`feat/1744-android-choosing-picker`)

### Task 3: The choice model and the picker's names

**Files:**
- Create in `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/objects/choosing/`: `CardChoiceModel.kt`, `MomentObjectNames.kt`
- Modify: `res/values/strings.xml`, `res/values-fr/strings.xml` (the six `path_objects_pick_*` names)
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/objects/choosing/CardChoiceModelTest.kt`, `MomentObjectNamesTest.kt`

**Interfaces:**
- Consumes: `MomentObjects.allowed`, `MomentObjects.resolve`, `MomentObjectSnapshot`, Task 1's `PebbleCompletePayload.skinOnly`, `runCatchingCancellable`.
- Produces:
  ```kotlin
  enum class CardChoicePhase { CHOOSING, SAVING, FAILED, DONE }

  @Immutable data class CardChoiceState(
      val momentId: String,
      val snapshot: MomentObjectSnapshot,
      val options: List<String>,      // slugs of MomentObjects.allowed(snapshot)
      val selection: String,
      val drawn: String,              // what the moment draws as stored: the opening slug, then the last saved one
      val phase: CardChoicePhase,
  ) { val needsSave: Boolean get() = selection != drawn }

  /** Port of iOS CardChoiceModel. Main-thread only; the host ViewModel owns it and launches confirm. */
  class CardChoiceModel(
      momentId: String,
      snapshot: MomentObjectSnapshot,
      drawn: String,
      private val save: suspend (PebbleCompletePayload) -> Unit,
  ) {
      val state: StateFlow<CardChoiceState>
      fun select(slug: String)                         // ignored while SAVING, once DONE, or for a slug not in options; FAILED → CHOOSING
      fun step(offset: Int)                            // moves within options, clamped at both ends (TalkBack's adjust)
      fun replaceSnapshot(snapshot: MomentObjectSnapshot)   // options follow; selection kept if still offered, else drawn = resolve(drawn, snapshot).slug and selection = drawn
      suspend fun confirm(): Boolean                   // true when the host may leave
  }

  object MomentObjectNames {
      /** The picker's name for a slug; one this build does not know is "Classic" (iOS MomentObjectNames). */
      @StringRes fun nameRes(slug: String): Int
  }
  ```
  `confirm`: SAVING → return false (no second call); `!needsSave` → DONE, true; else phase SAVING **before the first suspension**, `save(PebbleCompletePayload.skinOnly(momentId, selection))`, success → `drawn = selection`, DONE, true; failure → `Log.e("card-choice", …)`, FAILED, false. `nameRes` maps through `MomentObjects.INSTANT.slug` … `CASSETTE.slug` in a `when`, `else` → classic.

- [ ] **Step 1: Write the failing tests.** `CardChoiceModelTest` (`runTest` on `MainDispatcherRule`; snapshots from `ObjectSnapshots.snapshot`, `momentId = "m-1"`; a `SaveRecorder` fake holding `payloads: MutableList<PebbleCompletePayload>`, `failNext: Boolean`, `gate: CompletableDeferred<Unit>?`), iOS `CardChoiceModelTests` verbatim:
  - `the picker opens on the drawn model`: (no photo, no words) drawn `"tag"` → `selection == "tag"`, `phase == CHOOSING`, `!needsSave`.
  - `keeping the drawn model saves nothing`: `confirm()` true, no payload, `DONE`.
  - `a change is one call carrying only moment_id and skin`: words, drawn `"telegram"`, `select("tag")` → `needsSave`; `confirm()` true; `payloads == listOf(PebbleCompletePayload.skinOnly("m-1", "tag"))`; `DONE`.
  - `a failed save keeps the screen and the choice, and retries`: `failNext`; `select("tag")`; `confirm()` false, `FAILED`, `selection == "tag"`; `confirm()` true, `DONE`, two payloads.
  - **Review Focus 4**, `a confirm while one is in flight makes no second call`: `gate` set; `select("tag")`; `val first = async { model.confirm() }; runCurrent()` → `SAVING`; `confirm()` returns false at once; `select("classic")` leaves `"tag"`; `gate.complete(Unit)`; `first.await()` true; one payload; `DONE`.
  - `a confirm during a save is not a failure`: as above, phase stays `SAVING` until the gate opens, then `DONE`, one payload.
  - `a model the moment does not meet cannot be selected`: drawn `"tag"` (no photo) → `select("instant")` leaves `"tag"`; `"instant" !in options`.
  - `the row offers the met models, classic last`: photo, drawn `"instant"` → `options == MomentObjects.allowed(snapshot).map { it.slug }`, `options.last() == "classic"`.
  - `adjusting steps through the row and stops at its ends`: drawn `"tag"` (no photo, no words) → `options.first() == "tag"`; `step(-1)` stays; `step(1)` → `options[1]`; `step(10)` → `options.last()`.
  - `words read later offer telegram and keep the selection`: (no photo, no words) drawn `"tag"`; `replaceSnapshot(words)` → `"telegram" in options`, `selection == "tag"`.
  - `a selection the new content no longer meets falls back to the drawn model`: words, drawn `"tag"`, `select("telegram")`, `replaceSnapshot(no words)` → `selection == "tag"`.
  - `a stored model the new content no longer meets falls to what the Path draws, and keeping it saves nothing`: (photo, words) drawn `"instant"`; `replaceSnapshot(no photo, words)` → `selection == "telegram" == MomentObjects.resolve("instant", newSnapshot).slug`, `!needsSave`; `confirm()` true, no payload.
  - `a tap after the choice is done changes nothing`: words, drawn `"telegram"`, `confirm()`, then `select("tag")` → `"telegram"`.
  - `MomentObjectNamesTest` (Robolectric, `@Config(qualifiers = "en")` and a second class or method with `"fr"`), iOS `MomentObjectNamesTests`: rows `("classic","Classic","Classique") ("instant","Instant","Instantané") ("old-print","Old print","Vieux tirage") ("tag","Tag","Étiquette") ("telegram","Telegram","Télégramme") ("cassette","Cassette","Cassette")` resolve to those strings; `nameRes("future-model") == R.string.path_objects_pick_classic`; every `MomentObjects.all` slug has a non-blank name that differs from the slug for all but `cassette`.
- [ ] **Step 2: Run, expect failure** (`--tests 'app.pbbls.android.features.path.objects.choosing.*'`).
- [ ] **Step 3: Implement** both files and the six strings.
- [ ] **Step 4: Run the task's tests (and `LocalizationParityTest`), then the gates.** PASS.
- [ ] **Step 5: Commit** `feat(android): the card choice model` (+ Co-Authored-By).

### Task 4: The picker composable, its lab entry and its previews

**Files:**
- Create: `features/path/objects/choosing/MomentCardPicker.kt`, `features/path/objects/choosing/DrawnObject.kt`
- Modify: `res/values/strings.xml`, `res/values-fr/strings.xml` (`path_objects_its_card`, `path_objects_pick_subtitle`, `path_objects_looks_good`, `path_objects_card_save_error`, `path_objects_card_row`); `app/src/debug/kotlin/app/pbbls/android/ObjectLabActivity.kt` (a "Picker" toggle)
- Create: `app/src/screenshotTest/kotlin/app/pbbls/android/MomentCardPickerScreenshots.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/objects/choosing/MomentCardPickerTest.kt`

**Interfaces:**
- Consumes: Task 3; stack 1's `MomentObjectDrawings.of`, `MomentObjects.registered`, `ObjectSizes.pathWidth` / `openedWidth`, `MomentObjectContext`, `SpineCardShell` (`features/path/spine/SpineCard.kt`), `rememberReduceMotion()`.
- Produces:
  ```kotlin
  /** One registered model drawn at [width]: classic inside its SpineCardShell (palette, snapshot.valence.polarity, snapshot.intensity), as ObjectLabContent does; any other model bare. An undrawn spec logs once and draws classic. */
  @Composable internal fun DrawnObject(spec: MomentObjectSpec, snapshot: MomentObjectSnapshot, width: Dp, context: MomentObjectContext, modifier: Modifier = Modifier)

  object PickerTags { fun option(slug: String): String = "picker-option-$slug"; const val ROW = "picker-row" }

  /** "Its card": stateless over CardChoiceState; the host owns the model, launches confirm, and leaves on DONE. */
  @Composable fun MomentCardPicker(
      state: CardChoiceState,
      context: MomentObjectContext,
      onSelect: (String) -> Unit,
      onStep: (Int) -> Unit,
      onConfirm: () -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
  Layout, top to bottom, in a vertical scroll inside `BoxWithConstraints` (`readableWidth()`): title (`path_objects_its_card`, `MaterialTheme.typography.titleLarge`, `semantics { heading() }`) and subtitle (`bodyMedium`, `onSurfaceVariant`), centred; the selected model large: `DrawnObject(registered(selection), snapshot, ObjectSizes.openedWidth(maxWidth), context.copy(form = OPENED))` in a `Crossfade` of 200 ms keyed on the selection (`snap()` under Reduce Motion); the row: a `LazyRow` (`testTag(PickerTags.ROW)`, items keyed by slug) of every option drawn by `DrawnObject` at `ObjectSizes.pathWidth(aspect, snapshot.intensity, column)` with `column = maxWidth.value - 32f` and `context.copy(form = PATH)`, scaled with `graphicsLayer` to a 132 dp height inside a box of the scaled size, its picker name under it (`bodySmall`), the selection ringed (2 dp `BorderStroke` in `colorScheme.primary`, 5 dp outside the object, `MaterialTheme.shapes.small`), each option `clickable { onSelect(slug) }` with `testTag(PickerTags.option(slug))` and `semantics { hideFromAccessibility() }`; the selection is brought into view on change (`animateScrollToItem`, `scrollToItem` under Reduce Motion); the error line `path_objects_card_save_error` in `colorScheme.error` when `FAILED`; one full-width stock `Button` reading `path_objects_looks_good`, `action_retry` when `FAILED`, a `CircularProgressIndicator` in place of the label while `SAVING`, disabled while `SAVING` or `DONE`. The whole picker carries `semantics { paneTitle = <its card> }` so TalkBack announces it. The row's semantics (on the `LazyRow`): `contentDescription = path_objects_card_row`, `stateDescription = <picker name of selection>`, `progressBarRangeInfo = ProgressBarRangeInfo(index, 0f..(options.size - 1), steps = max(0, options.size - 2))`, `setProgress { target -> onStep(target.roundToInt() - index); true }` (TalkBack adjusts it like a slider, the mirror of iOS's adjustable row). If the snapshot has a photo and no ratio, each model's `aspect` takes the pending square, as the hosts do; the host settles the ratio (Task 5, Task 7).

- [ ] **Step 1: Write the failing tests** (`MomentCardPickerTest`, Robolectric `@GraphicsMode(NATIVE)`, `@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en")`, `PebblesTestHarness { PebblesTheme { … } }`, states built directly with `CardChoiceState(…)` over `ObjectSnapshots.snapshot`):
  - `shows its title, subtitle and one button`: "Its card", "Pick how this moment looks.", "Looks good" displayed; the root has pane title "Its card".
  - `the row offers the options in order, classic last`: words snapshot, options `["tag","telegram","classic"]`: nodes `PickerTags.option(...)` exist for the three, their left edges ascending in that order.
  - `tapping an option selects it`: click `PickerTags.option("tag")` → `onSelect` received `"tag"`.
  - `the row reads as one adjustable control`: node `PickerTags.ROW` has content description "Card" and state description "Telegram" (selection `"telegram"`); `performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }` from index 1 → `onStep` received `1`.
  - `a failure shows the line and Try again`: `phase = FAILED` → "Couldn't save the card." and "Try again" displayed; click → `onConfirm` called once.
  - `the button is off while saving`: `phase = SAVING` → the button `assertIsNotEnabled()` and "Looks good" not displayed.
  - `French`: `qualifiers = "fr"` → "Sa carte", "C'est bon", row state "Télégramme".
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement** `DrawnObject`, `MomentCardPicker` and the five strings.
- [ ] **Step 4: Lab and previews.** `ObjectLabActivity` gains a fourth toggle "Picker" that shows `MomentCardPicker` over a `CardChoiceModel` built from `ObjectFixtures.photo(Photo.LANDSCAPE)` (drawn `MomentObjects.OLD_PRINT.slug`), `noPhotoWords()` (drawn `TELEGRAM`), `noPhotoVoice()` (drawn `CASSETTE`), cycling with a button, with a save that succeeds after 600 ms (`delay`), confirm launched in the activity's `lifecycleScope`. `MomentCardPickerScreenshots.kt`: `@PreviewTest` each annotated `@Preview(name = "paper")`, `@Preview(name = "night", uiMode = UI_MODE_NIGHT_YES)`, `@PreviewFrench`: `PickerPhotoFamily` (landscape photo, drawn `old-print`, options instant, old-print, tag, classic), `PickerWords` (drawn `telegram`), `PickerVoice` (drawn `cassette`), `PickerFailed` (words, `FAILED`), and `PickerLargeFont` (words, `@PreviewLargeFont`, paper only). Context from `ObjectFixtures.context(snapshot)`.
- [ ] **Step 5: Run the task's tests, then the gates; open the lab on the emulator** (Pixel 7 AVD, `adb install` the debug APK, launch "Object Lab", toggle Picker): swipe and tap the row; TalkBack on, the row reads "Card, Telegram" and volume/swipe-up adjusts it; animator duration scale 0 (Reduce Motion), the swap has no crossfade. Note what you saw in your report.
- [ ] **Step 6: Commit** `feat(android): the card picker` (+ Co-Authored-By).

---

## Part 3 — card step (`feat/1744-android-choosing-card-step`)

### Task 5: "Sa carte" in the flow's state

**Files:**
- Modify: `features/path/complete/CompleteFlowState.kt`, `CompleteFlowModel.kt`, `CompleteFlowViewModel.kt`; `navigation/PebblesKeys.kt` (`CompleteOrigin`)
- Test: `features/path/complete/CompleteFlowModelTest.kt`, `CompleteFlowViewModelTest.kt` (extend), `navigation/CompleteOriginTest.kt` (extend)

**Interfaces:**
- Consumes: Task 2's `before`, `sentProposal`, `sentExisting`; Task 3's `CardChoiceModel`, `CardChoiceState`, `CardChoicePhase`; `SnapAspectCache` (`cached(prefix)`, `suspend ratio(prefix)`); `MomentObjects.resolve`.
- Produces:
  - `enum class SuccessPhase { RICHER, CARD }` (in `CompleteFlowState.kt`); `CompleteFlowState.successPhase: SuccessPhase = SuccessPhase.RICHER`.
  - `CompleteFlowModel.showCard()`: from `step == SUCCESS && completed != null && successPhase == RICHER` only, sets `CARD` with an `ADVANCE` buzz; anything else is a no-op with no buzz. `back()`, `advance()` stay no-ops on `SUCCESS` in both phases.
  - `CompleteOrigin.HOME_TASK` (new value, appended last, KDoc "Home's pebble task: a moment saved earlier"; `restart()` → null); member properties in the enum body: `val followsASave: Boolean` (true for `CAPTURE`, `HOME_NEW_PEBBLE`, `QUICK_MOMENT`) and `val landsOnPath: Boolean` (false for `CARD` only), each an exhaustive `when` with no `else`.
  - `CompleteFlowEffect.Finished` (data object): the flow is over and lands (Task 6 maps it per origin).
  - `CompleteFlowUiState.card: CardChoiceState? = null`.
  - `CompleteFlowViewModel` gains the constructor dependency `snapAspect: SnapAspectCache` and: `fun onDone()` (the success step's main action: `showCard()` when a card exists, else emits `Finished`), `fun selectCard(slug: String)`, `fun stepCard(offset: Int)`, `fun confirmCard()` (launches `withContext(NonCancellable) { if (choice.confirm()) emit Finished }`; its `save` is `{ writes.completePebble(it) }` and nothing else). `onClose()` and `onSystemBack()` are ignored while the card's phase is `SAVING`; on `CARD` they emit `Dismiss`. `onExit()` is unchanged (back on the `RICHER` phase still leaves without landing).
  - The card is built in `complete()`'s success branch, in the same `coroutineScope` as the karma and glyph reads: `after = async { runCatchingCancellable { reads.loadMoment(id) }…getOrNull() }`. `val source = after ?: before` (null → no card; `Log.w`); `prefix = source.sortedSnaps.firstOrNull()?.storagePath`; `snapshot = MomentObjectSnapshot.from(source, prefix?.let(snapAspect::cached))`; `stored = sentProposal?.let { CompleteSkin.kept(it, sentExisting) } ?: source.pebble?.skin`; `drawn = MomentObjects.resolve(stored, snapshot).slug`; the `CardChoiceModel` is held in the ViewModel and its `state` collected into `uiState.card`. When the ratio was not cached, `viewModelScope.launch { snapAspect.ratio(prefix)?.let { choice.replaceSnapshot(choice.state.value.snapshot.withRatio(it)) } }`. `onResumed()`'s re-read also calls `choice.replaceSnapshot(MomentObjectSnapshot.from(detail, currentRatio))` when a card exists.

- [ ] **Step 1: Write the failing tests.**
  - `CompleteFlowModelTest`: `succeed starts on the end screen` (`successPhase == RICHER`); `showCard moves forward once` (`CARD`; again → still `CARD`, one `ADVANCE` buzz in all); `showCard before a completion does nothing` (no buzz); `no way back from the card` (on `CARD`: `back()`, `advance()` leave `SUCCESS`/`CARD`, no buzz).
  - `CompleteOriginTest`: `landsOnPath` is false for `CARD` only; `followsASave` is true for `CAPTURE`, `HOME_NEW_PEBBLE`, `QUICK_MOMENT` and false for `CARD`, `HOME_TASK`; `HOME_TASK.restart() == null`; the existing restart test unchanged.
  - `CompleteFlowViewModelTest` (the `Harness` gains `snapAspect = SnapAspectCache(urls = SnapURLCache(provider, backgroundScope, nowMillis = { 0L }), scope = backgroundScope, decoder = decoder)` with `provider` and `decoder` as in `PebbleDetailViewModelTest.snapAspect()`, the decoder settable, `SnapBoundsDecoder { null }` by default):
    - `a completion opens the card on the saved proposal`: after `complete()`, `uiState.card!!.drawn == "tag"`, `selection == "tag"`, `options == listOf("tag", "classic")` (`m-1` has no photo, words or voice); `flow.successPhase == RICHER`.
    - `the card opens from the read after the write`: `read.loadedMomentIds` gains a third `m-1` after the write; the card's snapshot is `MomentObjectSnapshot.from(<the moment the fake returns>, null)`.
    - **Review Focus 2** (extends Task 2's test): with both pre-write reads failed and the post-write read succeeding → `card != null`, `drawn == MomentObjects.resolve(null, snapshot).slug`.
    - `with no read at all there is no card, and Done lands`: all three reads fail → `card == null`; `onDone()` emits `Finished`.
    - `Done opens the card, and Looks good unchanged writes nothing and lands`: `onDone()` → `successPhase == CARD`, no `Finished`; `confirmCard()` → `write.completed.size == 1` (only the completion), effect `Finished`.
    - `a changed card is one call with moment_id and skin, then lands`: `selectCard("classic")`, `confirmCard()` → `write.completed.last() == PebbleCompletePayload.skinOnly("m-1", "classic")`; `Finished`; `achievements.fireCheckCount` and `write.karmaReads.size` are what they were after the completion.
    - `a failed card save keeps the card and retries`: `write.failOnComplete` armed after the completion, `selectCard("classic")`, `confirmCard()` → `card.phase == FAILED`, `selection == "classic"`, no `Finished`; `confirmCard()` again → `Finished`.
    - **Review Focus 4**, `Looks good twice writes once`: `write.gate` set after the completion, `selectCard("classic")`, `confirmCard()` twice, open the gate → exactly one `skinOnly` payload, one `Finished`.
    - **Review Focus 1**, `back and close wait for the card's save`: `write.gate` set, `selectCard("classic")`, `confirmCard()`; `onSystemBack()` and `onClose()` emit nothing while `SAVING`; open the gate → `Finished`. On `CARD` with no save in flight, `onClose()` emits `Dismiss` and no `Finished`.
    - **Review Focus 3**, `words added on the end screen reach the card`: card opened on `"tag"` (no words); the fake's `m-1` replaced by one with `description = "Rain on the window."`; `onResumed()` twice (first resume is skipped) → `"telegram" in card.options`, `selection == "tag"`.
    - **Review Focus 5**, `the probed ratio reaches the card without moving the selection`: `m-1` with one snap, decoder `SnapBoundsDecoder { 600 to 400 }`, nothing cached → right after the completion `card.snapshot.photoRatio == null`; after `advanceUntilIdle()` it is `1.5f` and `selection` is unchanged.
    - `Record another never opens the card`: nothing to call on the ViewModel (the screen calls the host's lambda); assert instead that after the completion, without `onDone()`, `successPhase == RICHER` and no write beyond the completion happens (`write.completed.size == 1`).
- [ ] **Step 2: Run, expect failure** (`--tests 'app.pbbls.android.features.path.complete.*' --tests 'app.pbbls.android.navigation.CompleteOriginTest'`).
- [ ] **Step 3: Implement.** Hilt provides `SnapAspectCache` already (it is `@Singleton @Inject`); fix every other `CompleteFlowViewModel(` construction in tests (`grep -rn "CompleteFlowViewModel(" apps/android/app/src/test`).
- [ ] **Step 4: Run the task's tests, then the gates.** PASS.
- [ ] **Step 5: Commit** `feat(android): the card phase of the complete flow's success step` (+ Co-Authored-By).

### Task 6: "Sa carte" on screen, the landing, and the record

**Files:**
- Modify: `features/path/complete/CompleteFlowScreen.kt`, `features/path/flow/steps/RecordRicherStep.kt` (label), `navigation/Navigator.kt`, `navigation/PebblesEntryProvider.kt` (Complete entry, QuickMoment entry, Home's `onOpenComplete`), `res/values/strings.xml`, `res/values-fr/strings.xml` (delete `richer_done`), `apps/android/CLAUDE.md` (divergence table: one row), `docs/decisions/log.md` (one entry)
- Test: `navigation/NavigatorTest.kt` (extend), `apps/android/app/src/test/kotlin/app/pbbls/android/ui/CompleteFlowTest.kt` (update and extend)

**Interfaces:**
- Consumes: Task 5 (`onDone`, `selectCard`, `stepCard`, `confirmCard`, `uiState.card`, `CompleteFlowEffect.Finished`, `SuccessPhase`, `CompleteOrigin.landsOnPath`/`followsASave`/`HOME_TASK`); Task 4's `MomentCardPicker`.
- Produces:
  - `Navigator.landOnMoment(momentId: String)`: `goBack()`, `openAtRoot(PebblesKey.Path)`, `navigateToDetail(PebblesKey.PebbleDetail(momentId))` — the quick save's navigation, now one function; `QuickMoment`'s `onSaved` calls it (no behaviour change).
  - `CompleteFlowScreen(…, onFinished: () -> Unit, …)` (new required parameter): `CompleteFlowEffect.Finished` → `onFinished()`. The entry passes `onFinished = { if (key.origin.landsOnPath) navigator.landOnMoment(key.momentId) else navigator.goBack() }`.
  - Home's `onOpenComplete` opens `PebblesKey.CompletePebble(it, CompleteOrigin.HOME_TASK)`; the valence step's "Moment saved" subtitle shows when `origin.followsASave` (was `origin != CARD`; same result for every existing origin).
  - `CompleteFlowContent` gains `onSelectCard: (String) -> Unit = {}`, `onStepCard: (Int) -> Unit = {}`, `onConfirmCard: () -> Unit = {}`; on `SUCCESS` it shows `RecordRicherStep` for `RICHER` and, for `CARD` with `uiState.card != null`, a column: a `CenterAlignedTopAppBar` with no title and one actions `IconButton` (`R.drawable.ic_x_circle`, `action_close`) calling `onClose`, then `MomentCardPicker(card, context, …)` with `context = MomentObjectContext(palette = <the screen's palette>, soulsById = refs.souls.associateBy { it.id }, form = OPENED)`. The two phases cross-fade (`AnimatedContent` on the phase, `EnterTransition.None togetherWith ExitTransition.None` under Reduce Motion). `RecordRicherStep`'s `onDone` is wired to `viewModel::onDone`.
  - `RecordRicherStep`'s main button reads `record_action_continue` (iOS Decision 8: "Done" became "Continue" because a screen follows); `richer_done` is deleted from both string files.

- [ ] **Step 1: Write the failing tests.**
  - `NavigatorTest`: `landing on a moment opens its page on the Path`: from Home's stack `[Home, CompletePebble("m")]` → `topLevelRoute == Path`, Path's stack `[Path, PebbleDetail("m")]`, Home's stack `[Home]`; from Path's stack `[Path, CompletePebble("m")]` → Path's stack `[Path, PebbleDetail("m")]`.
  - `ui/CompleteFlowTest` (app UI test): replace every `onText(R.string.richer_done)` with `onText(R.string.record_action_continue)` and walk on:
    - `a bare moment becomes a pebble from its read page…`: after Continue, "Its card" (`path_objects_its_card`) is displayed; click "Looks good" → "Its card" does not exist and the read page's ⋯ (`more_actions_a11y`) is displayed; `writes.completed.size == 1` and `writes.completed.single().skin == "tag"` (the fixture moment has no photo, words or voice; if the test's fixture has some, use `MomentObjects.proposal(...)` on it rather than editing the fixture).
    - `the end screen shows its rows…, and Continue then Looks good lands on the read page`: as today, then Continue, Looks good → the read page; `writes.completed.size == 2` (completion + visibility; keeping the card wrote nothing).
    - `a changed card is saved and lands`: Continue, tap the `classic` option (`PickerTags.option("classic")`), Looks good → `writes.completed.last() == PebbleCompletePayload.skinOnly("moment-1", "classic")`, the read page shows.
    - `a failed card save keeps the card with Try again`: `writes.failOnComplete` armed after the completion; change the card, Looks good → "Couldn't save the card." and "Try again" displayed, "Its card" still displayed; Try again → the read page.
    - `close on the card leaves without landing`: Continue, ✕ (`action_close`) → the read page (CARD origin pops back), no write beyond the completion.
    - `back on the end screen leaves it, and nothing was lost`: unchanged (back on `RICHER` still leaves; "Its card" never shown).
    - `Record another from a capture opens a fresh photo step with nothing left over`: unchanged, plus "Its card" never displayed.
    - `a pebble made from a capture lands on its page on the Path`: through Path's + (capture), complete, Continue, Looks good → the Path tab is selected and the new moment's read page (⋯) is displayed.
- [ ] **Step 2: Run, expect failure** (`--tests 'app.pbbls.android.navigation.NavigatorTest' --tests 'app.pbbls.android.ui.CompleteFlowTest'`).
- [ ] **Step 3: Implement.** Then the record, in this part's PR:
  - `apps/android/CLAUDE.md` divergence table, one row: `| "Sa carte" follows the Complete flow's success step, not a stone ceremony (Android has none, #1692) | #1744 |`.
  - `docs/decisions/log.md`, one entry in the format of its neighbours (scope `android`): **"2026-12-20 — Android shows 'Sa carte' after the success step (#1744)"**: Context (iOS shows it after the stone ceremony; Android has no ceremony); Decision (a second phase of the success step, after its main action, relabelled Continue as on iOS; Record another skips it; ✕ and back leave with the proposal kept; while a skin save is in flight the flow cannot be left, so the page below always reloads after it; after Looks good the flow lands: back onto the moment's page when it opened from there, otherwise on its page on the Path through the quick save's navigation, Home's pebble task now included); Why (spec 2026-12-20, maintainer's choice); Consequences (when #1692 lands, "Sa carte" moves behind the ceremony; the Complete flow reads its moment's content instead of receiving it from the host, unlike iOS); Supersedes none; Refs #1744, the Android spec.
- [ ] **Step 4: Run the task's tests, then the gates.** PASS. On the emulator, signed in (the maintainer signs in to a throwaway; never type a password): Path's + → save & complete → Continue → change the card → Looks good lands on the new moment's page; Home's pebble task the same; from a bare moment's page, Looks good returns to it and the print plays; ✕ on "Sa carte" returns to the origin. Note anything that differs from iOS in your report.
- [ ] **Step 5: Commit** `feat(android): choose the card after the success step, then land on the moment` (+ Co-Authored-By).

---

## Part 4 — change card (`feat/1744-android-choosing-change-card`)

### Task 7: "Change card" from a pebble's menu

**Files:**
- Modify: `features/path/PebbleDetailViewModel.kt`, `features/path/PebbleDetailScreen.kt` (`DetailTopBar`, `PebbleDetailContent`, the screen), `res/values/strings.xml`, `res/values-fr/strings.xml` (`path_objects_change_card`)
- Test: `features/path/PebbleDetailViewModelTest.kt` (extend), `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/PebbleDetailMenuTest.kt` (new, Robolectric)

**Interfaces:**
- Consumes: Tasks 1, 3, 4; `MomentObjectSnapshot.from(detail, ratio)`, `MomentObjects.resolve`.
- Produces:
  - `PebbleDetailViewModel`: `val cardChoice: StateFlow<CardChoiceState?>`; `fun openCardChoice(ratio: Float?)` (no-op unless the loaded detail has a pebble; stops the voice; `snapshot = MomentObjectSnapshot.from(detail, ratio)`, `drawn = MomentObjects.resolve(detail.pebble.skin, snapshot).slug`, `save = { writes.completePebble(it) }`); `fun selectCard(slug: String)`; `fun stepCard(offset: Int)`; `fun confirmCard()` (in `viewModelScope` + `NonCancellable`: `val wrote = state.needsSave`; on `confirm()` true → `cardChoice = null`, and `reload()` when `wrote`); `fun closeCardChoice()` (ignored while `SAVING`).
  - `PebbleDetailContent(…, onChangeCard: () -> Unit = {}, …)` and `DetailTopBar(…, onChangeCard: () -> Unit)`: a `DropdownMenuItem` (`path_objects_change_card`) after Edit pebble and before the divider, pebble only (iOS order: Edit moment, Edit pebble, Change card, Delete).
  - The screen: `onChangeCard = { viewModel.openCardChoice(ratio) }`; when `cardChoice != null`, a stock `ModalBottomSheet(sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { cardChoice.phase != SAVING }), onDismissRequest = viewModel::closeCardChoice)` holding `MomentCardPicker(choice, MomentObjectContext(palette, soulsById, form = OPENED), …)`. No landing, no print: the page reloads in place.

- [ ] **Step 1: Write the failing tests.**
  - `PebbleDetailViewModelTest` (the file's existing construction; the fixture pebble from `UiFixtures.momentPebble()`; a detail with `description = "Rain."`, no photo, `pebble.skin = null`):
    - `change card opens on what the page draws`: `openCardChoice(null)` → `cardChoice.value!!.drawn == "telegram"`, `selection == "telegram"`, `options == listOf("tag", "telegram", "classic")`.
    - `a stored model opens on itself`: `pebble.skin = "tag"` → `drawn == "tag"`.
    - `keeping the drawn model saves nothing and closes`: `confirmCard()` → `write.completed` empty, `cardChoice.value == null`, no extra `loadMoment`.
    - `a change sends moment_id and skin, then reloads in place`: `selectCard("classic")`, `confirmCard()` → `write.completed == listOf(PebbleCompletePayload.skinOnly("moment-1", "classic"))`, `cardChoice.value == null`, `read.loadedMomentIds.size` grew by one, the state stays `Content` throughout (no `Loading`).
    - `a failed change keeps the sheet`: `write.failOnComplete` armed → `cardChoice.value!!.phase == FAILED`; `closeCardChoice()` then closes it.
    - `the sheet stays while the change saves`: `write.gate` set → `closeCardChoice()` leaves `cardChoice.value!!.phase == SAVING`; open the gate → `null`.
    - `a bare moment has no card to change`: `UiFixtures.momentDetail(pebble = null)` → `openCardChoice(null)` leaves `null`.
  - `PebbleDetailMenuTest` (Robolectric NATIVE, `PebblesTestHarness { PebblesTheme { PebbleDetailContent(uiState = PebbleDetailUiState.Content(<detail>), …, initialMenuOpen = true) } }`), iOS `HeldCardMenuTests`:
    - `a pebble's menu: edit moment, edit pebble, change card, delete last`: the four texts displayed with top edges ascending in that order; clicking "Change card" calls `onChangeCard` once.
    - `a bare moment's menu has no change card`: `UiFixtures.momentDetail(pebble = null)` → "Edit moment" and "Delete" displayed, "Change card" does not exist.
- [ ] **Step 2: Run, expect failure** (`--tests 'app.pbbls.android.features.path.PebbleDetailViewModelTest' --tests 'app.pbbls.android.features.path.PebbleDetailMenuTest'`).
- [ ] **Step 3: Implement** and add the string.
- [ ] **Step 4: Run the task's tests, then the gates.** On the emulator: a pebble with no stored model gets `tag` and the Path draws it after closing (once stack 3 draws objects on the Path; in this stack check the write in `adb logcat` / the network inspector); choosing the drawn model closes with no request. PASS.
- [ ] **Step 5: Commit** `feat(android): change a pebble's card from its menu` (+ Co-Authored-By).

---

### Task 8: Stack end — map, device check, submission

**Files:** none in the repo beyond what earlier tasks touched.

- [ ] **Step 1: Arkaik.** Through `arkaik-mcp` only (if the tools are not available, say so and stop this step; never edit `docs/arkaik/bundle.json`): find the "Its card" view iOS's stack added to the Complete flow, and the Complete flow's and the opened page's Android acceptances; move the Android ones this stack delivers to `development` (`update_node`). If the "Its card" view has no Android coverage, add it (`metadata.product: app`) and link it from the opened page. Never `live`.
- [ ] **Step 2: Device check on the emulator** (Pixel 7 AVD; the maintainer signs in to a throwaway account; the agent drives): the four journeys of Task 6 Step 4 and Task 7 Step 4, in French, at font scale 2, in dark, with TalkBack on for "Sa carte" (pane announced, row adjusts, button reads). Compare with the iOS app's "Sa carte" (iPhone 15, or the iOS screenshots under `lab-assets/arkaik-screens/` if no iPhone is at hand). List every difference in the top PR body; fix in this stack only what is drift in this stack's code.
- [ ] **Step 3: Submit the stack** with the `gh-stack` skill when the coordinator says so: four PRs bottom to top, titles from the parts table, bodies `Part of #1744` (the top one too: #1744 stays open for stacks 3 and 4), key files, the decisions each carries (part 1: the content comes from the flow's own read; part 3: the landing and the Continue label; part 4: the sheet), `Data safety: no change`, labels `feat` + `android` + `ui`, milestone M64 · New Path. No Kritik finding id, no `## Lab Note`. Never merge.
- [ ] **Step 4: Build journal**, after submission: `node scripts/journal/drop-pebble.mjs --size small --valence highlight --collection Android …` (title ≤ 50 chars, first person, plain words, no PR numbers), with a screenshot of "Sa carte" if one was taken.

---

## Self-review notes (for the executor's reviewer)

- Spec coverage, stack 2: `PebbleCompletePayload` gains `skin` (Task 1); the proposal with the pebble's domains when the pebble has none (Task 2); the picker with the moment large, the allowed models in a row to swipe or tap, classic last, one button (Tasks 3–4); "Sa carte" after the success step's main action, no dot, no way back, Record another skips it, ✕ keeps the proposal, lands on the moment's page (Tasks 5–6); never on edit, not in the autosave (Task 5 builds the card only in `complete()`; `CompleteSnapshot` untouched); a different choice is a second call with `moment_id` and `skin`, keeping saves nothing, a failure keeps the screen with a retry (Tasks 3, 5, 7); "Change card" in a pebble's ⋯ only (Task 7); the print waits for the skin save's reload (Global Constraints "Leaving", pinned by Review Focus 1); strings from iOS en + fr (Global Constraints); the divergence row and the decision (Task 6); Robolectric proofs Done → Sa carte → landing, Record another skips, retry (Task 6).
- iOS pieces deliberately not ported: `CompletingContent` (Android reads the moment it completes; Task 2), `TabNavigation.intentRevision` (Android lands by pushing the page, not through a Path intent), `HeldCardModel.isLoading` (Android's page reloads only on resume, after the flow is gone), VoiceOver focus on the title (Android announces the pane title).
- Type names used across tasks: `CompleteSkin.Existing` (Task 2 → 5), `CardChoiceModel` / `CardChoiceState` / `CardChoicePhase` (Task 3 → 4, 5, 7), `MomentObjectNames.nameRes` (Task 3 → 4), `PickerTags` and `MomentCardPicker` (Task 4 → 6, 7), `SuccessPhase`, `CompleteFlowEffect.Finished`, `CompleteOrigin.landsOnPath` / `followsASave` / `HOME_TASK` (Task 5 → 6), `Navigator.landOnMoment` (Task 6), `PebbleCompletePayload.skinOnly` (Task 1 → 3, 5, 6, 7).
