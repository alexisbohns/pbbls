# Android moment objects, stack 3 (The open Path and the day tags) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Android Path draws every moment as its card model: on the rail (kept as a setting) and, by default, on the open Path, with no rail, a material tag for each day and a week calendar. A bare moment's object flies to its page and shows there at the top. At the end of a completion, the pebble's mark prints onto the object, recto up (MarkPrint), replacing the old card print.

**Architecture:** A `PathPreferences` class on `SettingsStore` holds `path.layout` and `path.dayTag.style`. `SpineSlot` (taken out of `SpinePebble`) draws a moment's resolved object, or a `SpineEntry` for a stored classic with no photo. The rail places it in its column and the open layout centres it (`SpineObjectRow`). `SpineWeek` builds different rows per layout: the line, the calendar, the tiles, a `DayLine` per day, an object row per moment, the mouth. The held card's recto and the bare page draw the same object, so the shared-bounds flight runs object to object. `MarkPrint` crossfades the bare object into the pebble's object and lands its mark, with timing from the pure `MarkPrintMotion` and `PrintStart`. The day tags port `Spine/DayTag/` value for value: the marks come from the date, there is one raster per tag, and two bundled Latin subsets.

**Tech Stack:** Kotlin, Jetpack Compose (BOM material3 1.5, M3 Expressive `SegmentedListItem`), Preferences DataStore through `SettingsStore`, `android.icu` date skeletons, Hilt, JUnit 4 + Robolectric (`@GraphicsMode(NATIVE)`), Compose Preview Screenshot Testing (renders on demand), Macrobenchmark (`:baselineprofile`), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md` (section "Stack 3 — The open Path and the day tags", plus "Constraints" and "Where Android differs on purpose"). It is bound by `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` ("The Path without the rail", "How a bare moment opens") and the decision log entry of 2026-12-20 on day tags. iOS plan: `docs/superpowers/plans/2026-12-14-moment-objects-path.md` (Decisions 1–11, its tests). iOS reference code on `main` at `d7878e3e7`: `apps/ios/Pebbles/Features/Path/Spine/{SpineSlot,SpineObjectRow,DayLine,WeekCalendarView}.swift`, `Spine/Logic/{PathLayout,WeekCalendar,SpineLayout,SpineDates}.swift`, `Spine/DayTag/*`, `Card/{MarkPrint,MarkPrintMotion,BareMomentPage,HeldCardPage}.swift`, `Card/Logic/PrintStart.swift`, `Settings/SettingsSheet.swift` (`pathSection`). iOS tests: `apps/ios/PebblesTests/Spine/{WeekCalendarTests,DayTagTests,PathLayoutTests}.swift`, `PebblesTests/Card/{MarkPrintMotionTests,PrintStartTests,CardFlightTests}.swift`. Stack 1's plan (`2026-12-20-android-moment-objects-stack1-objects.md`) defines every `objects` name this plan uses. Stack 2 (`…-stack2-choosing.md`) meets "the print waits for the skin save's reload" in the flow itself: while a skin save is in flight, ✕, back and sheet dismissal are ignored, so the page's resume reload (which sets `completing`) always follows the save. Task 11 adds no gate of its own and must keep that order.

## Parts of this stack (bottom to top)

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1813-android-path-layout` | `feat(android): choose the path's layout in settings` | 1, 2 |
| 2 | `feat/1813-android-path-objects` | `feat(android): draw every moment as its object on the path and the held card` | 3, 4 |
| 3 | `feat/1813-android-path-open` | `feat(android): the open path, objects centred with no rail` | 5, 6 |
| 4 | `feat/1813-android-path-calendar` | `feat(android): the week calendar on the open path` | 7, 8 |
| 5 | `feat/1813-android-path-markprint` | `feat(android): a bare moment opens on its object and the mark prints onto it` | 9, 10, 11 |
| 6 | `feat/1813-android-path-day-tags` | `feat(android): label each day of the open path with a material tag` | 12, 13, 14, 15 |
| — | (on part 6) | | 16 (stack end: measures, decision log, map) |

Why this split, and why it differs from the suggested one:

- **The objects come before the open layout.** Android's stack 1 left the hosts unchanged, so this stack moves the Path onto objects (part 2) before it builds anything that centres them.
- **The calendar comes after the open Path.** It is only drawn there, and a part that adds a composable and its strings with no caller would trip Lint's `UnusedResources`.
- **The bare page and MarkPrint share one part.** The page's new top object is the print's unsealed side, and the old print cannot leave until its replacement lands.
- **The day tags come last.** Part 3 gives each open day a plain date line, and part 6 swaps that line for the tag.

Issue #1813, milestone M64 · New Path. Part 1 branches from the base the coordinator names: the tip of stack 2, or `main` once stacks 1–2 are merged. Each later part branches from the tip of the part below. Every branch carries `-android` (Vercel deploy quota).

## Global Constraints

- **Mirror iOS:** port the measures, timings, palette values and tables value for value from the files named in each task. Never edit an iOS expectation to make Android pass.
- **Settings:**
  - Keys and raw values: `path.layout` ∈ {`rail`, `open`}, default **`open`**; `path.dayTag.style` ∈ {`embossed`, `typed`, `corners`, `masking`}, default **`embossed`**. An unknown stored value reads as the default. Raw values are stored; never rename them.
  - Settings rows are stock Material 3 (`ListGroup`, `SegmentedListItem`), per the platform-native chrome rule and the spec's divergence table.
- **Every moment is an object:** `SpineEntry` (the text line) is drawn only when `MomentObjects.drawsObject(moment)` is false, which means a stored `classic` with no photo. A bare moment draws its proposal, unsealed.
- **Open layout measures** (iOS `SpineLayout.Open`, `SpineLayout.Calendar`): margin 20, column `min(width − 40, 330)`, object x `max((width − objectWidth) / 2, 20)`, feed top 12, day top 40, label gap 14, object gap 28, day bottom 34. On the open layout the calendar sits between the week line and the tiles; an empty week has no calendar.
- **The rail stays as it is today:** forced left-to-right, raked ground, stones, leaders. The open layout follows the layout direction (no LTR wrapper), so the calendar mirrors in RTL.
- **MarkPrint** (iOS `MarkPrintMotion`):
  - Timing: 1200 ms; the crossfade 250 ms; the press at 0.6; swap 0–0.3; mark 0.3–0.8; blocks 0.6–1, with bare blocks out over 0.6–0.8 and pebble blocks in over 0.8–1.
  - It lands **recto up**. Reduce Motion (on Android, `rememberReduceMotion()` is animator duration scale 0) cuts straight to the end state.
  - The old print (`CardCompletion`, `CompletionMotion`, `PrintPart`, the ghost-stone flight) and its verso-up landing go.
  - Nothing new is built on the verso; stack 4 removes it.
- **Day tags:**
  - Marks: tilt, drift, cuts and tears come from the date's `y-m-d` key, never random. Tilt ranges: embossed 1.6°, typed 1.2°, corners none, masking 2°.
  - Faces: embossed Space Mono Bold, typed Courier Prime, corners Caveat (`ObjectType.hand`), masking Reenie Beanie.
  - One raster per tag. Rotation is 0 at large font scales.
  - TalkBack: the tag itself is silent. The `DayLine` is a heading that reads the long date, with "still" as the state of an empty day; "still" is never written on the tag.
- **Weight and battery:** nothing animates at rest. Each object and tag is drawn once and reused (`drawWithCache` / `Modifier.objectRaster`). Grain tiles are made off the main thread (`@DefaultDispatcher`), only for the kinds on screen. No `rememberInfiniteTransition`, no `Modifier.blur`.
- **Dates:**
  - Use ICU skeletons through `android.icu.text.DateFormat.getInstanceForSkeleton`: `EEEEd` ("Thursday 5", "jeudi 5") for a calendar cell and a tag's words; `EEEEMMMMd` ("Monday, October 5", "lundi 5 octobre") for a day's heading.
  - The stack 1 rule holds. A test asserts iOS's string first. If Robolectric's ICU differs only in locale data (en `EEEEd` may come out "5 Thursday"), keep Android's output as the expectation, write `// iOS: "…"` beside it, and list it in the part's PR body. Never pin a pattern to imitate Apple.
- **Colours and type:**
  - `ThemeLiteralsTest` forbids `Color(0x…)`, literal `RoundedCornerShape(<n>)` and `.copy(fontSize = …)` in `features/` and `core/ui`. Tag materials go in `core/designsystem/objects/DayTagPalette.kt`; tag type goes in `core/designsystem/objects/DayTagType.kt`.
  - Chrome comes from `MaterialTheme.colorScheme` and `PebblesTheme.spine.colors`. No red anywhere.
- **Code boundaries:** Konsist enforces `core` never importing `features`. `PathPreferences` and its enums live in `core/data`. The Path-only drawing lives in `features/path/spine/` (`daytag/` for the tags), and the print lives in `features/path/card/`. Debug code goes in `app/src/debug/kotlin/app/pbbls/android/`.
- **Strings:** add them to `res/values/strings.xml` and `res/values-fr/strings.xml`, with wording from iOS's `Localizable.xcstrings`. `LocalizationParityTest` keeps en/fr parity, and an apostrophe in a resource is escaped `\'`. Words printed as a material (the tag's date) are computed, never resources.
- **Logging:** `android.util.Log` with tag `"path"` on every failure path; `runCatchingCancellable`, never a bare `catch (e: Exception)`.
- **Scope and PRs:**
  - No refactor beyond what a task names. A move is its own commit, with no change of value.
  - Each PR body says `Data safety: no change` and carries no Kritik finding id and no `## Lab Note`.
- **Renders** are on demand: previews go under `app/src/screenshotTest/kotlin/app/pbbls/android/`, and CI only compiles them.
- **Commits** are conventional, lowercase, scope `android`, and every message ends with the line `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Commit or push only when the coordinator says so; never merge.

**Gates** (every task, from the repo root; `ANDROID_HOME` must be exported or the scripts silently no-op):

```bash
export ANDROID_HOME=$HOME/Library/Android/sdk
(cd apps/android && ./gradlew :app:testDebugUnitTest --tests '<the task’s test classes>')   # the task's own tests
npm run lint --workspace=@pbbls/android      # ktlintCheck
npm run test --workspace=@pbbls/android      # testDebugUnitTest (includes Konsist, ThemeLiteralsTest, LocalizationParityTest)
npm run build --workspace=@pbbls/android     # assembleDebug
(cd apps/android && ./gradlew lint compileDebugScreenshotTestKotlin)   # Android Lint gate + previews compile (CI runs both)
```

Expected: every command exits 0, and `./gradlew lint` reports no new finding. Never run `updateLintBaseline` to hide one; a pure file move un-filters baseline entries, so regenerate the baseline and diff it by issue id. For device or emulator runs, copy `apps/android/secrets.properties` from the main checkout into the worktree (otherwise the APK crashes at launch).

## Review Focus

These are the five inputs most likely to bite a person, each pinned by a test in the task that owns the code:

1. **A crowded day** (eight moments, mixed models, one stored classic with no photo). The open layout centres every object, and the entry sits at the margin. Every row key is unique, and the calendar badge reads "8". → Task 5 `a crowded day keeps one row per moment` and Task 7 `the badge: none for one, the count to nine, then 9+`.
2. **A tall portrait at intensity 3 on a 320 dp phone.** It is capped at 400 dp high and never wider than the column (280). → Task 5 `a tall portrait is capped`.
3. **Font scale 2.0.** The calendar's type stops growing at its ceiling, the tag stops tilting and its size stays ≤ its max, the settings rows wrap and never truncate, and the object frames do not change. → Task 8 `the calendar holds at the largest font`, Task 12 `sizes stop at their ceiling`, Task 14 `no tilt at a large font scale`.
4. **Leaving the page mid-print** (back, or rotation during MarkPrint). A recreation lands at rest and never prints twice, and the moment's flight back to the Path is off while printing. → Task 10 `a restore finds a print under way and cuts it short`, Task 11 `a recreation mid-print lands at rest`.
5. **Tapping a calendar day whose line is scrolled off, or a future day.** A past day scrolls its line to the top and takes TalkBack focus. A future day is not a button and nothing happens. → Task 8 `a tap scrolls the day's line to the top and focuses it` and `a future day is not a button`.

---

## Part 1 — `feat/1813-android-path-layout`

### Task 1: `PathPreferences`

**Files:**
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/core/data/PathPreferences.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/core/data/PathPreferencesTest.kt`

**Interfaces:**
- Consumes: `SettingsStore` (`settings[key]`, `settings.set(key, value)`), `stringPreferencesKey`. Test helpers `InMemoryPreferencesStore()` and `inMemorySettings(store)` (`core/data/testing/InMemorySettings.kt`), as `HomeShortcutsPreferenceTest` uses them.
- Produces:
  ```kotlin
  /** How the Path lays a week out (iOS PathLayout). [raw] is stored: never rename it. */
  enum class PathLayout(val raw: String) { RAIL("rail"), OPEN("open") }

  /** The open Path's day label material (iOS DayTagStyle). [raw] is stored: never rename it. */
  enum class DayTagStyle(val raw: String) { EMBOSSED("embossed"), TYPED("typed"), CORNERS("corners"), MASKING("masking") }

  @Singleton
  class PathPreferences @Inject constructor(private val settings: SettingsStore) {
      val layout: PathLayout       // unknown or absent → OPEN
      val dayTagStyle: DayTagStyle // unknown or absent → EMBOSSED
      fun setLayout(value: PathLayout)
      fun setDayTagStyle(value: DayTagStyle)
      companion object {
          val LAYOUT = stringPreferencesKey("path.layout")
          val DAY_TAG_STYLE = stringPreferencesKey("path.dayTag.style")
      }
  }
  ```
  Same shape as `HomeShortcutsPreference`: each read is Compose state through `SettingsStore`. The class is documented as written by Settings (`features/profile`) and read by the Path (`features/path`).

- [ ] **Step 1: Write the failing test.** Ports iOS `PathLayoutTests` and the storage cases of `DayTagTests`:
  - `stored values are stable`: `PathLayout.entries.map { it.raw } == listOf("rail", "open")`; `DayTagStyle.entries.map { it.raw } == listOf("embossed", "typed", "corners", "masking")`.
  - `the keys are ios's`: `PathPreferences.LAYOUT.name == "path.layout"`; `PathPreferences.DAY_TAG_STYLE.name == "path.dayTag.style"`.
  - `defaults are open and embossed`: on an empty store, `layout == OPEN` and `dayTagStyle == EMBOSSED`.
  - `an unknown stored value falls back`: store `"frames"` under `path.layout` → `OPEN`; `"sticker"` under `path.dayTag.style` → `EMBOSSED`.
  - `a choice round-trips`: `setLayout(RAIL)` → `layout == RAIL` and the store holds `"rail"`; `setDayTagStyle(MASKING)` → `"masking"`.
- [ ] **Step 2: Run** `--tests 'app.pbbls.android.core.data.PathPreferencesTest'` → FAIL (unresolved).
- [ ] **Step 3: Implement** as above.
- [ ] **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): keep the path's layout and day label choices` (+ Co-Authored-By).

### Task 2: The Path section in Settings, and the Path reads the layout

**Files:**
- Modify: `features/profile/SettingsContent.kt`:
  - `SettingsDeviceChoices` gains `pathLayout: PathLayout`.
  - `SettingsActions` gains `onPathLayoutChange: (PathLayout) -> Unit`.
  - `SettingsDeviceSections` places a new `SettingsPathSection` after the Home section.
- Modify: `features/profile/SettingsViewModel.kt` (inject `PathPreferences`; `val pathLayout get() = path.layout`; `fun setPathLayout(value: PathLayout)`), `features/profile/SettingsScreen.kt` (wires both).
- Modify: `features/path/PathViewModel.kt` (inject `PathPreferences`; `val pathLayout: PathLayout get() = path.layout`, the `hapticsOn` pattern).
- Modify: `app/src/screenshotTest/kotlin/app/pbbls/android/SettingsScreenshots.kt` (the new choice in its fixtures).
- Modify: `res/values/strings.xml`, `res/values-fr/strings.xml`.
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/profile/SettingsPathSectionTest.kt`; extend the existing `SettingsViewModelTest` if present, or `PathPreferencesTest` otherwise.

**Interfaces:**
- Consumes: Task 1. Also `ListGroup`, `ListGroupItemScope` (`shapes`, `colors`), and `SegmentedListItem` + `SingleChoiceSegmentedButtonRow`, used exactly as `SettingsHomeSection` uses them.
- Produces:
  ```kotlin
  /** Settings' Path group: the layout now; the day labels join it in Task 15. */
  @Composable internal fun SettingsPathSection(layout: PathLayout, onLayoutChange: (PathLayout) -> Unit, modifier: Modifier = Modifier)
  ```
  `PathViewModel.pathLayout: PathLayout` is read by Task 6.
- Strings (en / fr), from iOS:

  | Key | en | fr |
  |---|---|---|
  | `settings_path_header` | Path | Chemin |
  | `settings_path_layout` | Layout | Disposition |
  | `settings_path_layout_rail` | With the rail | Avec le rail |
  | `settings_path_layout_open` | Without the rail | Sans rail |

  The layout row is one `SegmentedListItem` with the headline "Layout" and, under it, a two-segment `SingleChoiceSegmentedButtonRow`, in order rail, open. Segment labels wrap, never ellipsise (`softWrap = true`, no `maxLines`).

- [ ] **Step 1: Write the failing test.** `SettingsPathSectionTest` is Robolectric, wraps `PebblesTestHarness { PebblesTheme { … } }`, and holds the state in a `mutableStateOf(PathLayout.OPEN)`:
  - `the section reads Path and Layout`: nodes with the text "Path" (a heading), "Layout", "With the rail" and "Without the rail" exist.
  - `the open layout is selected by default`: the "Without the rail" node `assertIsSelected()`.
  - `a tap chooses the rail`: click "With the rail" → the state is `RAIL` and "With the rail" is selected.
  - `labels wrap at font scale 2`: under `LocalDensity` fontScale 2 on a 320 dp-wide host, "Without the rail" has no `TextLayoutResult.hasVisualOverflow` (use `onNodeWithText(...).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult]`).
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement**, add the strings, wire the ViewModels, update the previews.
- [ ] **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): choose the path's layout in settings` (+ Co-Authored-By).

---

## Part 2 — `feat/1813-android-path-objects`

### Task 3: `SpineSlot`: every moment drawn as its object on the rail

**Files:**
- Create: `features/path/spine/SpineSlot.kt`
- Modify:
  - `features/path/spine/SpinePebble.kt`: the card/entry branch, photo signing, ratio probe and long-press menu move into `SpineSlot`, in their own commit first, with no change of value. The stone stays.
  - `features/path/card/logic/CardFlight.kt`.
  - `features/path/PathViewModel.kt` (prewarm).
  - `app/src/debug/kotlin/app/pbbls/android/SpineLabWeek.kt` (passes through).
- Test: `features/path/spine/SpineSlotTest.kt`, `features/path/card/logic/CardFlightTest.kt` (existing; update), `features/path/PathGrainWarmTest.kt`

**Interfaces:**
- Consumes (stack 1): `MomentObjectSnapshot.from(moment: PathMoment, ratio: Float?)`, `MomentObjects.resolve(slug, snapshot: () -> MomentObjectSnapshot)`, `MomentObjects.drawsObject(moment)`, `MomentObjects.grains(moments)`, `MomentObjectDrawings.of(spec)`, `MomentObject.aspect/Draw`, `MomentObjectContext(palette, soulsById, soulOrder, namedInFull, form = PATH)`, `ObjectSizes.pathWidth(aspect, intensity, column: Float, slug)`, `MomentObjectSpec.wearsCardShell`, `ObjectGrainTiles.prewarm(kinds)`, `Modifier.objectImage(label)`. Today's code: `SpineCard`, `SpineCardShell`, `SpineEntry`, `CardSizes`, `stoneDescription`, `withVoiceNote`, `sharedCardBounds(momentId, enabled)`, `LocalSnapURLCache`, `SnapAspectCache`, and `@DefaultDispatcher CoroutineDispatcher` (`di/DispatchersModule.kt`).
- Produces:
  ```kotlin
  /**
   * One moment on the Path (iOS SpineSlot): its resolved object, or the text entry for a stored classic with no
   * photo. The object carries the shared bounds the held card's flight starts from, and one TalkBack node.
   * Tap opens the page (recto); long-press offers delete, as SpinePebble's card did.
   */
  @Composable internal fun SpineSlot(
      moment: PathMoment,
      palette: EmotionPalette?,
      soulsById: Map<String, SoulWithGlyph>,
      personsOrder: List<String>,
      aspect: SnapAspectCache?,
      column: Dp,
      zone: ZoneId,
      onOpen: (PathMoment) -> Unit,
      onRequestDelete: (PathMoment) -> Unit,
      modifier: Modifier = Modifier,
      ratioOverride: ((String) -> Float?)? = null,
  )

  /** The width SpineSlot draws [moment] at in [column] dp; the open layout centres by it (Task 5). */
  internal fun slotWidth(moment: PathMoment, ratio: Float?, column: Float): Float

  object CardFlight {
      /** A slot that draws an object flies to its page; the text entry does not (iOS lost hasPebble here, PR #1802). */
      fun spineCardFlies(drawsObject: Boolean): Boolean   // replaces spineCardFlies(hasPhotoCard, hasPebble)
      // heldCardFlies, placeholderFor: unchanged
  }
  ```
  How it is drawn:
  - Resolve: `spec = MomentObjects.resolve(moment.pebble?.skin, { MomentObjectSnapshot.from(moment, ratio) })`.
  - When `spec.wearsCardShell` (classic), the slot draws today's `SpineCard` exactly as `SpinePebble` drew it, at its `CardSizes` width, with `shell = sharedCardBounds(moment.id, enabled = CardFlight.spineCardFlies(true))`.
  - Otherwise it draws `MomentObjectDrawings.of(spec)!!.Draw(snapshot, slotWidth(...).dp, MomentObjectContext(palette, soulsById, personsOrder, form = PATH), Modifier.then(sharedCardBounds(moment.id, enabled = true)).objectImage(label))`.
  - When `!drawsObject(moment)` it draws today's `SpineEntry`.
  - The label is today's card description (`stoneDescription` + `withVoiceNote`).
  - `slotWidth` is `CardSizes.size(intensity, ratio, column).width` for classic, and otherwise `ObjectSizes.pathWidth(model.aspect(snapshot), intensity, column, spec.slug)`. Intensity is `moment.pebble?.intensity ?: 1`.

  Grain prewarm in `PathViewModel`: inject `@DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher`. Expose `val objectGrains: Set<ObjectGrain>`, which is the union of `MomentObjects.grains(…)` over every loaded week's moments (Task 15 adds the tag's kinds). Recompute it in `publish()`. When the set gains a kind, run `viewModelScope.launch(defaultDispatcher) { ObjectGrainTiles.prewarm(kinds) }`.

- [ ] **Step 1: Move.** Cut the card/entry branch out of `SpinePebble` into `SpineSlot` (photo signing, ratio probe, `combinedClickable`, the delete `DropdownMenu`), keeping today's `hasCard` test for now. Run `--tests 'app.pbbls.android.features.path.*'` → PASS. Commit alone: `quality(android): take the path's card slot out of the stone row` (+ Co-Authored-By).
- [ ] **Step 2: Write the failing tests.**
  - `CardFlightTest` (update): `spineCardFlies(true)` is true and `spineCardFlies(false)` is false. **Delete** the old two-argument cases. The `heldCardFlies` and `placeholderFor` cases stay as they are.
  - `SpineSlotTest` (Robolectric NATIVE, `PebblesTestHarness`), each against stack 1's `PebbleSkinFixtures`/`ObjectFixtures`:
    - `a bare moment with words draws its proposal, not the entry`: a `PathMoment` with `pebble = null`, `excerpt = "Coffee with Ana before the train."` and no photo. The node labelled by its description has `Role.Image`, and no node carries the entry's text style tag. Use whichever test tag `SpineEntry` already exposes; if none exists, assert that `onAllNodesWithText("Coffee", substring = true)` counts 0 visible text nodes, since the object is one image node.
    - `a stored classic with no photo draws the entry`: `pebble.skin = "classic"`, `firstSnapPath = null` → the entry's name text is shown.
    - `a tap opens and a long press offers delete`: click → `onOpen` called once with the moment. Long-click → a node with the delete string exists; clicking it calls `onRequestDelete`.
    - `slot width follows the model`: `slotWidth(classicMoment, 1f, 300f) == CardSizes.size(2, 1f, 300f).width`; for a bare moment with words, `slotWidth(…, null, 300f) == ObjectSizes.pathWidth(aspect, 1, 300f, slug)`.
  - `PathGrainWarmTest` (Robolectric; build the VM with fakes as `PathViewModelTest` does, `StandardTestDispatcher` as the default dispatcher; `ObjectGrainTiles.forgetTiles()` in `@Before`): after loading one week holding a bare moment whose proposal is `tag` (kraft), and `advanceUntilIdle()`, `ObjectGrainTiles.missing(setOf(ObjectGrain.KRAFT))` is empty and `viewModel.objectGrains` contains `KRAFT`. A week of classic photo cards leaves `objectGrains` empty and makes no tile (`ObjectGrainTiles.memoCount == 0`).
- [ ] **Step 3: Implement** the object branch, `slotWidth`, the new `spineCardFlies`, and the prewarm. Update every `spineCardFlies` caller.
- [ ] **Step 4: Run** → PASS; gates. Open the Spine Lab on the emulator: the fixture week shows objects in the rail's column, the stones stay on the line, and nothing animates at rest. Take one screenshot for the PR.
- [ ] **Step 5: Commit** `feat(android): draw every moment on the rail as its object` (+ Co-Authored-By).

### Task 4: The held card draws the object, and the mark can land on it

The spec's Opening and MarkPrint bullets need the held card's recto to be the same object the Path drew, so the flight runs object to object and the mark lands "on the object in the model chosen". Android never ran iOS part 1, so the leaf and the turn footer are still in the shell. This task keeps them for every model; stack 4 removes them. If stack 2 already routed `PebbleCard`'s recto through the resolved model, this task shrinks to `markLanding` and the flight test.

**Files:**
- Modify: `features/path/card/PebbleCard.kt` (the recto branch; new `markLanding` param), `features/path/spine/SpineCard.kt` (`SpineCardFace` gains `markLanding`), `features/path/objects/ClassicObject.kt` (passes `context.markLanding` to the face).
- Modify: `app/src/screenshotTest/kotlin/app/pbbls/android/PebbleDetailScreenshots.kt` (one held `tag` pebble, paper and night).
- Test: `features/path/card/PebbleCardObjectTest.kt`

**Interfaces:**
- Consumes: Task 3, and stack 1's `MomentObjectSnapshot.from(detail: MomentDetail, ratio)`, `ObjectSizes.openedWidth(available: Dp)`, `PebbleMarkLanding.opacity(landing)`, `PebbleMarkLanding.scale(landing)`, `PeopleLines.NAMED_ON_CARD`.
- Produces:
  ```kotlin
  @Composable internal fun PebbleCard(/* today's parameters */, markLanding: Float = 1f)
  @Composable internal fun SpineCardFace(/* today's parameters */, markLanding: Float = 1f)
  ```
  The recto branch:
  - The spec is resolved as in Task 3, from `MomentObjectSnapshot.from(detail, ratio)`.
  - When `spec.wearsCardShell` (classic), today's `SpineCardShell` + `CardRecto` + `CardLeaf` + `TurnFooter` stay unchanged. `CardRecto` hands `markLanding` to `SpineCardFace`, which applies `graphicsLayer { alpha = opacity(l); scaleX = scaleY = scale(l) }` to its stone node (the node `CardCompletionState` measured as `stone`).
  - Otherwise there is no shell. The page draws the object `form = OPENED` at `ObjectSizes.openedWidth(maxWidth)`, with `markLanding`, and puts `sharedCardBounds(detail.id, enabled = flies)` on the object node.
  - `CardLeaf` (dateline + words) goes under it, outside the object.
  - The `TurnFooter` stays. Turning shows `CardVerso` in its own `SpineCardShell` at the object's width, which is iOS's interim at `d0d71aa8a`.
  - `CardPlaceholder` is unchanged.

- [ ] **Step 1: Write the failing tests** (Robolectric NATIVE, `PebblesTestHarness`; detail fixtures from stack 1's `PebbleSkinFixtures.detailRow`):
  - `a classic pebble keeps its card`: `detailRow("\"classic\"")` with a photo → the card's dateline and the words show, inside the shell (today's test tag on the shell).
  - `a tag pebble draws its object with the words under it`: `detailRow("\"tag\"")` → one `Role.Image` node, and the words text "Coffee with Ana before the train." shows once, outside it.
  - `the mark lands with the landing`: for `detailRow("\"tag\"")` at `markLanding = 0f`, the composed object's `MomentObjectContext.markLanding` is 0. Capture it by drawing through a recording stub registered under `tag`, using stack 1's `MomentObjectStubs` pattern.
  - `a tag pebble turns to its verso`: click the turn control → the verso heading `R.string.card_verso_heading` shows.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates. On the emulator, open a classic, a tag and a bare moment from the rail: the classic and the tag fly, and the bare moment still fades (Task 9 makes it fly).
- [ ] **Step 5: Commit** `feat(android): the held card draws the moment's object` (+ Co-Authored-By).

---

## Part 3 — `feat/1813-android-path-open`

### Task 5: The open layout's measures and rows

**Files:**
- Create: `features/path/spine/logic/OpenLayout.kt`, `features/path/spine/logic/DayDates.kt`
- Create: `features/path/spine/WeekRows.kt`. Move the private `WeekRow` and `WeekItems` out of `SpineWeek.kt` unchanged, making them `internal`, in their own commit first. Then add the layout.
- Test: `features/path/spine/logic/OpenLayoutTest.kt`, `features/path/spine/WeekRowsTest.kt`, `features/path/spine/logic/DayDatesTest.kt`

**Interfaces:**
- Consumes: `SpineWeekBuilder.build(entry, zone, today)`, `SpineDay`, `SpineWeek` (logic), `PathLayout` (Task 1), `ObjectSizes.pathWidth`, `CardSizes`.
- Produces:
  ```kotlin
  /** The open Path's measures, in dp (iOS SpineLayout.Open). */
  internal object OpenLayout {
      const val MARGIN = 20f; const val MAX_COLUMN = 330f
      const val FEED_TOP = 12f; const val DAY_TOP = 40f; const val LABEL_GAP = 14f
      const val OBJECT_GAP = 28f; const val DAY_BOTTOM = 34f
      fun column(width: Float): Float                       // min(width − 2·MARGIN, MAX_COLUMN)
      fun objectX(width: Float, objectWidth: Float): Float  // max((width − objectWidth) / 2, MARGIN)
      fun dayPadTop(firstDay: Boolean): Float               // FEED_TOP for the first day, else DAY_TOP
      fun objectPadBottom(lastOfDay: Boolean): Float        // 0 for a day's last object, else OBJECT_GAP
  }

  internal sealed interface WeekRow {
      val key: String
      data object Line : WeekRow          // "line"
      data object Calendar : WeekRow      // "calendar" (open only, Task 8 draws it)
      data object Tiles : WeekRow         // "tiles"
      data class Seam(val day: SpineDay, val first: Boolean) : WeekRow                    // "day-${day.index}"
      data class Pebble(val moment: PathMoment, val place: StonePlace, val lastOfDay: Boolean) : WeekRow  // moment.id
      data object Mouth : WeekRow         // "mouth"
  }
  internal class WeekItems(week: SpineWeek, hasTiles: Boolean, empty: Boolean, layout: PathLayout = PathLayout.RAIL) {
      val rows: List<WeekRow>; val dayOfKey: Map<String, Int>
      fun indexOf(momentId: String): Int
      fun indexOfDay(dayIndex: Int): Int   // the row index of "day-$dayIndex", −1 when absent
  }

  /** ICU skeleton dates for the Path's day rows (iOS SpineDates.weekdayDay / longDay); cached per (skeleton, locale). */
  internal object DayDates {
      fun weekdayDay(date: LocalDate, locale: Locale): String   // "EEEEd": "Thursday 5", "jeudi 5"
      fun longDay(date: LocalDate, locale: Locale): String      // "EEEEMMMMd": "Monday, October 5", "lundi 5 octobre"
  }
  ```
  The existing `WeekRow` fields keep their names: add `first` and `lastOfDay` only if the moved code lacks them, and keep `place` (`StonePlace`, or whatever type the moved code uses) as is. `DayDates` formats a `LocalDate` at noon UTC with the formatter's zone set to UTC.
  - Rail rows: today's rows, unchanged.
  - Open rows: `[Line] + (if !empty: [Calendar]) + (if hasTiles: [Tiles])`, then per day `[Seam(day, first)] + day.moments.map { Pebble(…, lastOfDay) }`, then `[Mouth]` when today's code has one.
  - An empty week, open: `[Line]` plus whatever today's empty week shows after the line (the fresh-week invitation). No calendar.

- [ ] **Step 1: Move** `WeekRow`/`WeekItems` to `WeekRows.kt` unchanged. Run `--tests 'app.pbbls.android.features.path.*'` → PASS. Commit: `quality(android): take the week's rows out of the spine week` (+ Co-Authored-By).
- [ ] **Step 2: Write the failing tests** (iOS plan's tests, verbatim values):
  - `OpenLayoutTest`:
    - `open column`: `column(393f) == 330f`, `column(440f) == 330f`, `column(375f) == 330f`, `column(320f) == 280f`.
    - `the object frame is centred`: `objectX(393f, 250f) == 71.5f`, `objectX(393f, 330f) == 31.5f`, `objectX(320f, 330f) == 20f`.
    - **Review Focus 2**, `a tall portrait is capped`: `w = ObjectSizes.pathWidth(9f / 21f, 3, column(320f))` → `w <= 280f` and `w / (9f / 21f) <= 400.001f`.
    - `open pads`: `dayPadTop(true) == 12f`, `dayPadTop(false) == 40f`, `objectPadBottom(true) == 0f`, `objectPadBottom(false) == 28f`.
  - `WeekRowsTest` (on `SpineFixtureWeek.entry`, `.zone`, `.today`; copy what you need from the debug fixture into the test, as `MonthPageRestoreTest` uses it):
    - `the rail's rows are unchanged`: the keys equal what the pre-change `WeekItems` produced. Capture them in the Step 1 commit as a literal list in the test.
    - `the rail carries no calendar`.
    - `the open week: line, calendar, tiles, then days`: with `hasTiles = true`, keys start `["line", "calendar", "tiles", "day-0", …]`.
    - `an empty open week is only its line`: `empty = true` → no `"calendar"`, no `"day-…"` key.
    - `open ids survive a completion`: the same week with one bare moment turned into a pebble (same id) gives the same key list.
    - **Review Focus 1**, `a crowded day keeps one row per moment`: a day of 8 moments (models mixed via `skin` values classic, tag, telegram, null, and one stored classic with no photo) → 8 `Pebble` rows with distinct keys, only the last with `lastOfDay = true`.
    - `indexOfDay`: `indexOfDay(day.index)` points at that day's `Seam`; `indexOfDay(9) == -1`.
  - `DayDatesTest` (Robolectric for ICU): `weekdayDay(2026-11-05, fr) == "jeudi 5"`; `weekdayDay(2026-11-05, en) == "Thursday 5"` (ICU rule, see Global Constraints); `longDay(2026-10-05, en) == "Monday, October 5"`; `longDay(2026-10-05, fr) == "lundi 5 octobre"`.
- [ ] **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): the open path's measures and rows` (+ Co-Authored-By).

### Task 6: `DayLine`, `SpineObjectRow`, and the open `SpineWeek`

**Files:**
- Create: `features/path/spine/DayLine.kt`, `features/path/spine/SpineObjectRow.kt`
- Modify:
  - `features/path/spine/SpineWeek.kt`: new params; open branch; no `LayoutDirection.Ltr` wrapper and no `SpineGroundElement` rake on the open branch; `go` nudges on the open branch.
  - `features/path/PathScreen.kt` (or wherever `SpineWeek(...)` is called per pager page): passes `viewModel.pathLayout`.
  - `app/src/debug/kotlin/app/pbbls/android/SpineLabWeek.kt` and `SpineLabActivity.kt`: a layout toggle (rail/open) and a **dense week** fixture, a day of 8 mixed moments, which Task 16 scrolls.
  - `app/src/screenshotTest/kotlin/app/pbbls/android/SpineWeekScreenshots.kt`: the open layout, paper and night, en and fr, font scale 2.
- Test: `features/path/spine/OpenSpineWeekTest.kt`

**Interfaces:**
- Consumes: Tasks 3, 5; `StonePressRequests` (`request`, `claim`, `cancel`), `StoneMotion.Dip.DURATION` (520), `rememberReduceMotion()`, `PebblesTheme.spine.type.contentsDay`, `R.string.path_spine_still`.
- Produces:
  ```kotlin
  @Composable fun SpineWeek(/* today's parameters */, layout: PathLayout = PathLayout.RAIL)

  /**
   * A day's opening on the open Path (iOS DayLine): its label centred, one heading reading the long date, "still"
   * as its state when empty. Until Task 14 the label is DayDates.weekdayDay set in `contentsDay`; Task 14 swaps in DayTag.
   */
  @Composable internal fun DayLine(day: SpineDay, first: Boolean, modifier: Modifier = Modifier, focusRequester: FocusRequester? = null)

  /** One moment on the open Path (iOS SpineObjectRow): SpineSlot centred in the column, an entry at the margin. */
  @Composable internal fun SpineObjectRow(
      moment: PathMoment, lastOfDay: Boolean, palette: EmotionPalette?, soulsById: Map<String, SoulWithGlyph>,
      personsOrder: List<String>, aspect: SnapAspectCache?, zone: ZoneId, pressRequests: StonePressRequests,
      onOpen: (PathMoment) -> Unit, onRequestDelete: (PathMoment) -> Unit,
      modifier: Modifier = Modifier, ratioOverride: ((String) -> Float?)? = null,
  )
  ```
  How the open branch behaves:
  - The open `onOpen` calls the screen's `onOpen(moment, CardFace.RECTO)`.
  - DayLine semantics: `heading()`, `contentDescription = DayDates.longDay(day.date, locale)`, and when `day.still`, `stateDescription = stringResource(R.string.path_spine_still)`. The text label is `clearAndSetSemantics {}`. When `focusRequester != null` the line is `focusable()` with that requester; Task 8 uses it.
  - Padding: top `OpenLayout.dayPadTop(first)`, bottom `LABEL_GAP`.
  - SpineObjectRow takes `column = OpenLayout.column(maxWidth)` from `BoxWithConstraints`. It places the slot at `OpenLayout.objectX(maxWidth, slotWidth(...))` when `drawsObject`, else at `MARGIN` (start-aligned, so it mirrors in RTL). The bottom pad is `OpenLayout.objectPadBottom(lastOfDay)`.
  - The nudge: when `pressRequests.claim(moment.id)` succeeds, the row animates the slot's scale 1 → 0.97 → 1 over 520 ms. There is no nudge under reduce motion, and the row never opens. The `Animatable` is idle at rest.
  - On the open branch, `go` from a contents tile scrolls the moment's row to the centre of the viewport, then `pressRequests.request(moment.id)`.

- [ ] **Step 1: Write the failing tests** (`OpenSpineWeekTest`, Robolectric NATIVE, `PebblesTestHarness`, `SpineFixtureWeek` data, a 393 dp × 800 dp host):
  - `the open week has no rail`: no node carries the rail's ground or line test tag (use the tags the rail already has, or add `"spine-ground"` to `SpineGroundElement` in this task).
  - `each day line is a heading with its long date`: the first day's node has `SemanticsProperties.Heading` and `contentDescription == "Monday, October 5"` (en). The fixture's still Friday has `stateDescription == "still"`, and no visible text "still" exists on the open branch.
  - `objects are centred`: for a fixture moment drawn as an object, `boundsInRoot.left ≈ OpenLayout.objectX(393f, width)` (±0.5 dp) where `width = boundsInRoot.width`.
  - `a contents press scrolls and nudges, never opens`: call `go` for a moment, scrolled off at the bottom, through the tiles sheet's `onGo` (or a test seam on `SpineWeek`). Then `mainClock.advanceTimeBy(2000)` → the moment's row is visible and `onOpen` was not called.
  - `the open week follows RTL`: under `LayoutDirection.Rtl` the entry's `boundsInRoot.right ≈ 393 − 20`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Emulator check.** Default settings open the open Path. Switching to the rail in Settings changes the Path at once (no restart). Check the dense lab week at font scale 2, and in dark. Take screenshots for the PR.
- [ ] **Step 6: Commit** `feat(android): the open path, objects centred with no rail` (+ Co-Authored-By).

---

## Part 4 — `feat/1813-android-path-calendar`

### Task 7: The week calendar's cells and words

**Files:**
- Create: `features/path/spine/logic/WeekCalendar.kt`, `features/path/spine/WeekCalendarCopy.kt`
- Modify: `res/values/strings.xml`, `res/values-fr/strings.xml`
- Test: `features/path/spine/logic/WeekCalendarTest.kt`, `features/path/spine/WeekCalendarCopyTest.kt`

**Interfaces:**
- Consumes: `SpineWeek(weekStart, days)`, `SpineDay(date, index, moments, still, isToday)`, `PathMoment.pebble?.intensity`, `NumberWords.cardinal`, `R.plurals.path_spine_summary_pebbles` (`"%1$s pebble(s)"`, as `WrapCopy` uses it), `DayDates.weekdayDay` (Task 5).
- Produces:
  ```kotlin
  internal sealed interface CalendarState {
      data object Future : CalendarState
      data object Still : CalendarState
      data class Marked(val top: PathMoment, val count: Int) : CalendarState
  }
  internal data class WeekCalendarCell(val index: Int, val date: LocalDate, val state: CalendarState, val pebbles: Int, val isReading: Boolean) {
      val target: Int?      // index, null when Future (the row is WeekItems.indexOfDay(target))
      val badge: String?    // Marked with count ≥ 2: "2"…"9", above nine "9+"; else null
  }
  internal object WeekCalendar {
      /** Seven cells from [week].weekStart; a day missing from week.days is Future. reading = readingDay ?: week.days.firstOrNull()?.index */
      fun cells(week: SpineWeek, readingDay: Int?): List<WeekCalendarCell>
  }
  /** TalkBack words for a cell (iOS SpineCopy.calendarDay): "Thursday 5, two pebbles, amused". */
  internal object WeekCalendarCopy {
      fun day(cell: WeekCalendarCell, emotion: String?, resources: Resources, locale: Locale): String
  }
  ```
  Port the top stone from iOS `WeekCalendar.top(of:)`: the first moment with the highest pebble intensity, where a tie keeps the earlier one; if there is no pebble, the first moment.

  The clauses of `day` are: `DayDates.weekdayDay`; then "still" when `Still`; then, when `pebbles > 0`, `quantityString(path_spine_summary_pebbles, pebbles, NumberWords.cardinal(pebbles, locale))`; then the emotion when non-empty. Join them with `R.string.path_calendar_join` ("%1$s, %2$s", fr the same).

  New string (the two TalkBack strings the view reads land with it in Task 8, so Lint never sees an unused one):

  | Key | en | fr |
  |---|---|---|
  | `path_calendar_join` | %1$s, %2$s | %1$s, %2$s |

  "still" reuses `path_spine_still` (fr "calme"; check that the fr value is "calme" and align it with iOS if it is not).

- [ ] **Step 1: Write the failing tests.** Port iOS `WeekCalendarTests` on a week of Monday 2026-11-02, building `SpineWeek` through `SpineWeekBuilder.build` from a `WeekRollEntry` in zone `Europe/Paris`. The helper `moment(day, hour, intensity: Int?, id = random)` makes a bare moment when intensity is null.
  - `seven cells, each day's count or still` (today 2026-11-08): indices 0…6, dates match, still days `Still`, marked counts = moments, `pebbles` = moments with a pebble.
  - `the most intense pebble is the day's top stone` (intensities 1, 3, 2 on day 3 → the 3; count 3).
  - `a tie keeps reading order: the earlier wins`.
  - `a bare moment never beats a pebble` (bare at 8:00, pebble at 9:00 → the pebble; count 2; pebbles 1).
  - `a day of bare moments shows its first` (two bare on day 4 → `Marked(first, 2)`, pebbles 0).
  - **Review Focus 1**, `the badge: none for one, the count to nine, then 9+`: 8 moments on day 3 → `"8"`; 12 → `"9+"`; one → `null`; day 0 with none → `null`.
  - `days after today are future and go nowhere; an empty today is still`: one moment on day 0, today 2026-11-04 → indices 3…6 `Future`, `target == null`, `date == 2026-11-02 + index`; index 2 `Still` with `target == 2`; `cells[0].target == 0`.
  - `with no reading day, the first day reads`: only index 0 `isReading`; with `readingDay = 2`, only 2.
  - `a bare moment completed: the cell rebuilds with its pebble`: same id, intensity null → 2 → pebbles 0 → 1, top has a pebble, cells differ.
  - `WeekCalendarCopyTest` (Robolectric, en and fr resources via `createConfigurationContext`): moments on day 3 at 9:00 (intensity 2) and 11:00 (intensity 1), and one bare on day 4, today 2026-11-06:
    - `day(cells[3], "amused", en) == "Thursday 5, two pebbles, amused"`; fr with "amusé" → `"jeudi 5, deux galets, amusé"`.
    - `day(cells[1], null, en) == "Tuesday 3, still"`; fr `"mardi 3, calme"`.
    - `day(cells[5], null, en) == "Saturday 7"`; `day(cells[4], null, en) == "Friday 6"`; `day(cells[4], "", en) == "Friday 6"`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): the week calendar's cells and their words` (+ Co-Authored-By).

### Task 8: `WeekCalendarView`, wired, with scroll-to-day

**Files:**
- Create: `features/path/spine/WeekCalendarView.kt`
- Create: `core/designsystem/SpineCalendarTokens.kt`, a Spine-scoped token object for the calendar's radii (`ThemeLiteralsTest`).
- Modify: `features/path/spine/SpineWeek.kt` (draws `WeekRow.Calendar`; owns the day-line `FocusRequester`s and the scroll), `SpineWeekScreenshots.kt` (calendar paper and night, en and fr, font scale 2).
- Test: `features/path/spine/WeekCalendarViewTest.kt`

**Interfaces:**
- Consumes: Task 7; `StoneSeal(valence, palette, glyph, knockout, size = SealSize.CONTENTS)` (`core/ui/render/stone/StoneSeal.kt`), `SpineTypography.dayLetter` and `contentsTime`, `CalendarLabels.weekdayLetters` / `TextStyle.NARROW`, `rememberReadingDay`, `WeekItems.indexOfDay`, `DayLine(focusRequester)`.
- Produces:
  ```kotlin
  /** The open week's seven days (iOS WeekCalendarView): one row of cells, each a button to its day unless future. */
  @Composable internal fun WeekCalendarView(
      cells: List<WeekCalendarCell>, paletteFor: (PathMoment) -> EmotionPalette?,
      emotionName: (PathMoment) -> String?, onGo: (dayIndex: Int) -> Unit, modifier: Modifier = Modifier,
  )
  object SpineCalendarTokens { val BandShape: Shape /* RoundedCornerShape(16.dp) */; val BadgeShape: Shape /* CircleShape */ }
  ```
  Measures from iOS `SpineLayout.Calendar`:
  - The band: inset 20 dp, top 12, vertical padding 12, horizontal padding 4, on `surfaceContainerLow` with radius 16.
  - Each cell (`Modifier.weight(1f)`), top to bottom: the narrow weekday lowercased in `dayLetter` + `outline`, a gap of 6, a 28 dp box, a gap of 2, the day number in `contentsTime` + `onSurface`, a gap of 4, and a 5 dp reading dot (`READING_DOT`) when `isReading`, drawn in the same ink as today's contents reading dot.
  - The box holds the top stone's `StoneSeal` for `Marked`, a dashed circle of 18 dp (dash 2 on 3, `outlineVariant`) for `Still` and `Future`, and the badge: 0.8 × `contentsTime` on a `surface` capsule, offset (6, −4).
  - A `Future` cell is drawn at 40 % opacity and is not clickable.
  - The type stops scaling at font scale 1.3: wrap the band in `LocalDensity` with `fontScale = min(fontScale, 1.3f)`, the nearest step to iOS's cap at accessibility1.

  Semantics:
  - The band is a traversal group with `contentDescription = path_calendar_a11y`.
  - Each non-future cell has `role = Button`, `contentDescription = WeekCalendarCopy.day(cell, emotionName(top), …)`, and an `onClick` labelled `path_calendar_hint`.
  - A future cell is a plain node with its words and no click.

  In `SpineWeek`, `onGo(index)` does two things:
  - It scrolls `listState` to `items.indexOfDay(index)` with offset 0: `animateScrollToItem`, or `scrollToItem` under reduce motion.
  - It then calls `requestFocus()` on that day's `FocusRequester`, kept in a `remember(items) { mutableMapOf<Int, FocusRequester>() }`.

  The reading day comes from `rememberReadingDay`. It is read inside the cell's draw, so the list never recomposes for it, as the contents do today.

  New strings (iOS):

  | Key | en | fr |
  |---|---|---|
  | `path_calendar_a11y` | The week's days | Les jours de la semaine |
  | `path_calendar_hint` | Goes to this day | Va à ce jour |

- [ ] **Step 1: Write the failing tests** (`WeekCalendarViewTest`, Robolectric NATIVE, `PebblesTestHarness`; the open `SpineWeek` on a 393 × 800 host with a week of four past days):
  - `seven cells, the band named`: a node with `contentDescription == "The week's days"`, holding 7 child cells; a past cell's click action is labelled "Goes to this day" (fr "Va à ce jour").
  - **Review Focus 5**:
    - `a tap scrolls the day's line to the top and focuses it`: click day 3's cell, then `waitForIdle` → the node with heading `contentDescription` = day 3's long date has `boundsInRoot.top` within 1 dp of the list's top, and `assertIsFocused()`.
    - `a future day is not a button`: with today the week's Tuesday, cell 5 has no `SemanticsActions.OnClick`, and clicking at its bounds scrolls nothing (`listState.firstVisibleItemIndex` unchanged).
  - **Review Focus 3**, `the calendar holds at the largest font`: the band's height at fontScale 2 equals its height at 1.3 (±0.5 dp).
  - `an empty week has no calendar`: an empty current week → no node "The week's days".
  - `the rail has no calendar`: `layout = RAIL` → no node "The week's days".
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Emulator check:** tapping a day scrolls to it, TalkBack reads the cell's words and then moves to the day's heading, and an RTL pseudo-locale (`ar-XB`) mirrors the band. Take screenshots for the PR.
- [ ] **Step 6: Commit** `feat(android): the week calendar on the open path` (+ Co-Authored-By).

---

## Part 5 — `feat/1813-android-path-markprint`

### Task 9: A bare moment opens on its object

**Files:**
- Create: `features/path/card/GhostStone.kt`. Move `GhostStone`, `ghostDashes` and `drawGhostStone` out of `BareMomentPage.kt` unchanged, as their own commit (`ValenceFan` still uses `GhostStone`).
- Modify: `features/path/card/BareMomentPage.kt`, as a split:
  - `BareObject`: the unsealed object at the top.
  - `BareMomentBlocks`: the words, the voice, and the plain place block.
  - `BareMomentPage`: the two in a column.
  - The kicker line, the separate title, the matted photo, the album corners and the dashed place go.
- Modify: `features/path/PebbleDetailScreen.kt` (`PebbleDetailContent` passes the flight modifier to `BareObject`), `res/values*/strings.xml` (`bare_place_body` value), `PebbleDetailScreenshots.kt` (the bare page: with a photo, with words only, paper and night).
- Test: `features/path/card/BareMomentPageTest.kt` (new or extended)

**Interfaces:**
- Consumes: Tasks 3–4; `MomentObjectSnapshot.from(detail, ratio)`, `MomentObjects.resolve`, `ObjectSizes.openedWidth`, `sharedCardBounds`, `CardFlight.heldCardFlies(showing, printing, leaving)`, the existing words/voice composables of `BareMomentPage`.
- Produces:
  ```kotlin
  /** A bare moment's proposal, unsealed, at the page's width (iOS BareMomentPage's object). One TalkBack image. */
  @Composable internal fun BareObject(detail: MomentDetail, ratio: Float?, soulsById: Map<String, SoulWithGlyph>, modifier: Modifier = Modifier)
  /** Everything under the bare object: words, voice, then the place: kicker, sentence, Make it a pebble / Continue, Add a few words. */
  @Composable internal fun BareMomentBlocks(
      detail: MomentDetail, onComplete: () -> Unit, hasDraft: Boolean, onAddWords: (() -> Unit)?,
      voice: (@Composable (VoiceNote) -> Unit)?, zone: ZoneId, modifier: Modifier = Modifier,
  )
  @Composable internal fun BareMomentPage(
      detail: MomentDetail, ratio: Float?, soulsById: Map<String, SoulWithGlyph>, onComplete: () -> Unit,
      zone: ZoneId, hasDraft: Boolean, onAddWords: (() -> Unit)?, voice: (@Composable (VoiceNote) -> Unit)?,
      modifier: Modifier = Modifier, objectModifier: Modifier = Modifier,
  )
  ```
  - The `photoUrl`/`thumbUrl`/`placeModifier`/`ghostModifier` parameters go: the object signs its own photo, as stack 1's models do.
  - `objectModifier` carries `sharedCardBounds(detail.id, enabled = flies)` and, in Task 11, the print's object tracking.
  - The bare page now flies: `CardFlight.placeholderFor` and `heldCardFlies` are unchanged, because Task 3 made a bare slot fly.
  - Copy: `bare_place_body` is "It becomes a pebble once you say what it meant: a feeling and its weight, the parts of your life it touched, who was there." / « Il deviendra un galet quand tu diras ce qu\'il a compté : un sentiment et son poids, les parts de ta vie qu\'il a touchées, qui était là. » (iOS `bare.place.bodyObject` at `d0d71aa8a`). Keep the fr file's existing spacing before ":".
  - `bare_place_kicker` "Not a pebble yet", `bare_place_started` and the buttons are unchanged; stack 4 replaces the place block.

- [ ] **Step 1: Move** `GhostStone` → `GhostStone.kt`; run `--tests 'app.pbbls.android.features.path.*'` → PASS; commit `quality(android): give the ghost stone its own file` (+ Co-Authored-By).
- [ ] **Step 2: Write the failing tests** (`BareMomentPageTest`, Robolectric NATIVE):
  - `the bare page opens on its object`: a bare detail with words → the first node in traversal order is a `Role.Image` (the object). Then the words, then "Not a pebble yet", then "Make it a pebble".
  - `no matted photo and no dashed place`: no node with the old place's test tag or the ghost stone's description.
  - `continue when a draft waits`: `hasDraft = true` → "Continue" and "You started this" show.
  - `the sentence speaks of a pebble`: the text "It becomes a pebble once you say what it meant…" (substring "It becomes a pebble") shows.
- [ ] **Step 3: Implement.** **Step 4: Run** → PASS; gates; the emulator shows a bare moment flying from the open Path to its page and landing at the top.
- [ ] **Step 5: Commit** `feat(android): a bare moment opens on its object` (+ Co-Authored-By).

### Task 10: `MarkPrintMotion`, `PrintStart`, `MarkPrintState`

**Files:**
- Create: `features/path/card/logic/MarkPrintMotion.kt`, `features/path/card/logic/PrintStart.kt`, `features/path/card/MarkPrintState.kt`
- Test: `features/path/card/logic/MarkPrintMotionTest.kt`, `features/path/card/logic/PrintStartTest.kt`, `features/path/card/MarkPrintStateTest.kt`

**Interfaces:**
- Consumes: `PebbleMarkLanding.PRESS_AT` (0.6, stack 1), `BringIntoViewRequester`, `Animatable`.
- Produces:
  ```kotlin
  /** MarkPrint's timeline (iOS MarkPrintMotion), each phase a clamped linear ramp of t ∈ 0…1. */
  internal object MarkPrintMotion {
      const val DURATION_MS = 1200; const val CROSSFADE_MS = 250; const val PRESS_AT = 0.6f
      fun swap(t: Float): Float          // 0…0.3
      fun mark(t: Float): Float          // 0.3…0.8
      fun blocks(t: Float): Float        // 0.6…1
      fun bareBlocksOut(t: Float): Float // 0.6…0.8
      fun pebbleBlocksIn(t: Float): Float// 0.8…1
      fun firstHalf(t: Float): Float     // 0…0.5
      fun secondHalf(t: Float): Float    // 0.5…1
      fun timeline(elapsedMs: Long, durationMs: Int): Float   // clamped 0…1
  }
  internal enum class PrintStart { PRINT, SCROLL_THEN_PRINT, CROSSFADE;
      companion object {
          /** Over the bare object's rect and the viewport's, in one space (iOS PrintStart.decide). */
          fun decide(place: Rect?, viewport: Rect?, reduceMotion: Boolean): PrintStart
          fun cutsShort(printingFor: String?, momentId: String, hasPebble: Boolean): Boolean
      }
  }
  /** One print under way; [frozenAt] pins the timeline for previews. */
  @Stable internal class MarkPrintState(frozenAt: Float? = null) {
      val progress: Float              // Compose state, 0…1
      val crossfade: Boolean           // Compose state
      val done: Boolean                // progress == 1
      internal val objectRequester: BringIntoViewRequester
      /** Reduce motion → snapTo(1). Else decide(): SCROLL_THEN_PRINT brings the object into view, then PRINT; PRINT tweens DURATION_MS linear; CROSSFADE sets crossfade and tweens CROSSFADE_MS. */
      suspend fun play(reduceMotion: Boolean)
  }
  /** Records the bare object's bounds for [state] and carries its BringIntoViewRequester. */
  fun Modifier.markPrintObject(state: MarkPrintState): Modifier
  /** Records the page's viewport for [state]. */
  fun Modifier.markPrintViewport(state: MarkPrintState): Modifier
  ```
  Port the ramp ends and `decide`'s comparisons from `MarkPrintMotion.swift` and `PrintStart.swift` value for value. `decide`, in order:
  - reduce motion or a nil rect → `CROSSFADE`;
  - a place taller than the viewport + 1 → `CROSSFADE`;
  - a place whole inside the viewport → `PRINT`;
  - otherwise → `SCROLL_THEN_PRINT`.

- [ ] **Step 1: Write the failing tests:**
  - `MarkPrintMotionTest` (iOS verbatim):
    - `swap(0.3f) == 1f`; `mark(0.3f) == 0f`; `abs(mark(PRESS_AT) − PebbleMarkLanding.PRESS_AT) < 1e-4`; `blocks(0.6f) == 0f`; `mark(0.8f) == 1f`; `bareBlocksOut(0.8f) == 1f && pebbleBlocksIn(0.8f) == 0f`.
    - `never both`: for t in 0…1 step 0.01, `!(bareBlocksOut(t) < 1f && pebbleBlocksIn(t) > 0f)`.
    - `timeline(-1, 1200) == 0f`, `timeline(600, 1200) == 0.5f`, `timeline(3000, 1200) == 1f`.
  - `PrintStartTest` (iOS `PrintStartTests` verbatim, viewport `Rect(0f, 0f, 390f, 800f)`, `place(top, height) = Rect(16f, top, 374f, top + height)`):
    - below the fold `(1500, 400)` → `SCROLL_THEN_PRINT`;
    - cut by the foot `(600, 400)` → `SCROLL_THEN_PRINT`;
    - on screen `(100, 400)` → `PRINT`;
    - too tall `(1500, 1000)` → `CROSSFADE`;
    - reduce motion `(100, 400)` → `CROSSFADE`;
    - `place = null` → `CROSSFADE`.
  - **Review Focus 4**, `a restore finds a print under way and cuts it short`: `cutsShort(id, id, true)` is true. `cutsShort(null, id, true)`, `cutsShort(other, id, true)` and `cutsShort(id, id, false)` are false.
  - `MarkPrintStateTest` (`runTest` with Compose's `MonotonicFrameClock` from `createComposeRule().mainClock`, or `withContext(AndroidUiDispatcher.Main)` under Robolectric):
    - `play under reduce motion lands at once`: `play(true)` → `progress == 1f` with no frame advanced.
    - `a frozen state stays where it was pinned`: `MarkPrintState(0.5f).progress == 0.5f`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): the mark print's timeline and where it starts` (+ Co-Authored-By).

### Task 11: `MarkPrint` replaces the card print

**Files:**
- Create: `features/path/card/MarkPrint.kt`
- Modify `features/path/PebbleDetailScreen.kt`. The print block (today's lines ~194–247) becomes:
  - `printing` as today (`completing && detail != null && cutShort != detail.id`); the wait for the skin save lives in stack 2's flow, which cannot be left mid-save, so the reload that sets `completing` already carries the chosen skin;
  - `val print = remember(detail?.id, printing) { if (printing) MarkPrintState() else null }`;
  - `LaunchedEffect(print, completing)` with the same `printingFor`/`onCompletionShown` bookkeeping and `print.play(reduceMotion)`;
  - `printedOver` and `printedRequest` go, so `face = requestedFace`.
- Modify `PebbleDetailContent`:
  - `completion: CardCompletionState?` → `print: MarkPrintState?`.
  - While `print != null && !print.done` it draws `MarkPrint(...)`, else the page as today.
  - The page column carries `markPrintViewport`.
- Modify: `features/path/card/PebbleCard.kt` (drop `completion` and `Modifier.printing`), `features/path/card/CardVerso.kt` (drop `completion` and `printed`, and the live region they fed), `features/path/card/CardPageVoice.kt` (drop `completion`), `PebbleDetailScreenshots.kt` (MarkPrint frozen at 0.15, 0.6 and 1).
- Delete: `features/path/card/CardCompletion.kt`, and the tests `CardCompletionTest.kt`, `card/CardCompletionPlaceTest.kt` and `card/CompletionMotionTest.kt`. Grep `CompletionMotion|CardCompletion|PrintPart|COMPLETION_PAGE_TAG|printing\(` under `app/src` first; every hit is either updated here or deleted.
- Test: `features/path/card/MarkPrintTest.kt`, `features/path/PebbleDetailPrintTest.kt`, `PebbleDetailViewModelTest.kt` (unchanged; it must stay green).

**Interfaces:**
- Consumes: Tasks 4, 9, 10; `PebbleDetailUiState.Content(detail, completing, hasDraft)`, `viewModel.onCompletionShown()`.
- Produces:
  ```kotlin
  /**
   * The completion seen on the page (iOS MarkPrint): the bare object crossfades into the pebble's object and its mark
   * lands; the bare page's blocks give way to the pebble's. Hidden from TalkBack and untouchable while it runs.
   */
  @Composable internal fun MarkPrint(
      state: MarkPrintState,
      unsealed: @Composable () -> Unit,
      sealed: @Composable (markLanding: Float) -> Unit,
      bareBlocks: @Composable () -> Unit,
      pebbleBlocks: @Composable () -> Unit,
      modifier: Modifier = Modifier,
  )
  /** Lays both children at the top, measures both, and is as tall as lerp(first.height, last.height, ramp). */
  @Composable internal fun PrintSlot(ramp: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit)
  ```
  The print has two `PrintSlot`s:
  - The objects, `ramp = swap(t)`:
    - `unsealed` = `BareObject(...)` at alpha `1 − swap`, carrying `markPrintObject(state)`;
    - `sealed` = `PebbleCard(..., requestedFace = RECTO, markLanding = mark(t))` at alpha `swap`.
  - The blocks, `ramp = blocks(t)`:
    - `BareMomentBlocks` at alpha `1 − bareBlocksOut`;
    - `CardPageVoice` (the pebble page's blocks) at alpha `pebbleBlocksIn`.

  In crossfade mode the unsealed side and the bare blocks fade at `1 − firstHalf(t)`, the sealed side and the pebble blocks at `secondHalf(t)`, and `markLanding = 1f`.

  While it runs it has `clearAndSetSemantics {}` and a `pointerInput` that consumes every touch.

  At `done` the page shows the pebble at rest, recto up. Its object node gets `liveRegion = Polite` for `ANNOUNCE_HOLD_MS` (today's `announcing` window), so TalkBack reads the object's label once.

- [ ] **Step 1: Write the failing tests:**
  - `MarkPrintTest` (Robolectric NATIVE):
    - `PrintSlot` with children of 100 dp and 300 dp is 100 dp tall at ramp 0, 200 at 0.5 and 300 at 1.
    - `MarkPrint` frozen at 0.6: no node is focusable for TalkBack, and the sealed lambda received `markLanding == MarkPrintMotion.mark(0.6f)`.
  - `PebbleDetailPrintTest` (Robolectric, `PebbleDetailContent` with a fake state):
    - `the print lands recto up`: run a `MarkPrintState` to 1 → the verso heading "Your pebble" (`card_verso_heading`) is not displayed, and the object (`Role.Image`) is.
    - **Review Focus 4**, `a recreation mid-print lands at rest`: use `StateRestorationTester`; start the print, advance 300 ms, `emulateSavedInstanceStateRestore()` → no `MarkPrint` is composed and the page shows at rest (`printingFor` restored ⇒ `PrintStart.cutsShort`).
    - `the print draws the reloaded model`: a `Content(detail = detailRow("\"old-print\""), completing = true)` → the sealed slot draws `old-print` (the recording stub of Task 4 sees slug `old-print`), never the proposal for the bare moment. Stack 2's `back and close wait for the card's save` stays green.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement**, delete the old print, update the previews.
- [ ] **Step 4: Run** → PASS; gates. On the emulator: complete a bare moment from its page. The object stays in place, the mark lands at the press, and the pebble shows recto up. With animator scale 0 (`adb shell settings put global animator_duration_scale 0`, restored to 1 afterwards) it lands at once.
- [ ] **Step 5: Commit** `feat(android): the pebble's mark prints onto its object` (+ Co-Authored-By).

---

## Part 6 — `feat/1813-android-path-day-tags`

### Task 12: The tag faces, licences and materials

**Files:**
- Create:
  - `res/font/space_mono_bold.ttf`, copied byte for byte from `apps/ios/Pebbles/Resources/SpaceMono-Bold.ttf` (16 484 B);
  - `res/font/courier_prime.ttf`, from `CourierPrime-Regular.ttf` (23 844 B);
  - `assets/licenses/SpaceMono-OFL.txt` and `assets/licenses/CourierPrime-OFL.txt`, from `apps/ios/Pebbles/Resources/Licenses/`.
- Create: `core/designsystem/objects/DayTagType.kt`, `core/designsystem/objects/DayTagPalette.kt`
- Modify: `apps/web/docs/credits/en.md` and `fr.md`, the licence list the Android Settings "Credits" link opens:
  - name Space Mono (Copyright 2016 The Space Mono Project Authors, github.com/googlefonts/spacemono) and Courier Prime (Copyright 2015 The Courier Prime Project Authors, github.com/quoteunquoteapps/CourierPrime) under Typography;
  - "four typefaces" → "six";
  - the licence sentence names all six.
- Test: `core/designsystem/objects/DayTagTypeTest.kt`

**Interfaces:**
- Consumes: `DayTagStyle` (Task 1), `ObjectType.hand(size)` (stack 1, Caveat 600), `ReenieBeanieFamily` (`core/designsystem/PebblesHandTypography.kt`).
- Produces:
  ```kotlin
  object DayTagType {
      val SpaceMonoBold: FontFamily; val CourierPrime: FontFamily
      const val ACCESSIBLE_SCALE = 1.5f
      fun accessible(fontScale: Float): Boolean            // fontScale ≥ ACCESSIBLE_SCALE: no tilt
      fun base(style: DayTagStyle): Float                  // sp: 16 / 16 / 25 / 28
      fun max(style: DayTagStyle): Float                   // sp: 27 / 26 / 40 / 44
      fun tracking(style: DayTagStyle): Float              // em: 0.06 / 0.02 / 0 / 0
      /** base × fontScale, capped at max; the tag sits in a font-scale-1 frame and sizes itself by this. */
      fun size(style: DayTagStyle, fontScale: Float): TextUnit
      fun textStyle(style: DayTagStyle, fontScale: Float): TextStyle   // family, weight, size, letterSpacing
  }
  object DayTagPalette { /* every colour of iOS DayTagPalette.swift, by the same names, hex for hex; night variants as there */ }
  ```
  `DayTagPalette` copies `apps/ios/Pebbles/Features/Path/Spine/DayTag/DayTagPalette.swift` value for value, through `ObjectMaterials.hex(rgb, alpha)`. That includes the embossed tape stops (`0x3B3B40`@0, `0x1F1F23`@0.16, `0x121215`@0.62, `0x1D1D21`@1), the strip, the card, the corners, the masking tape by day (`0xE9D8AE`/`0xDDC99B` at 0.78) and by night (`0xE2D1A6`/`0xD3BF90` at 0.92), and each ink.

- [ ] **Step 1: Write the failing test** (`DayTagTypeTest`, Robolectric):
  - `faces are bundled and carry French`: for `R.font.space_mono_bold` and `R.font.courier_prime`, `ResourcesCompat.getFont(context, id)` is non-null, and `Paint().apply { typeface = it }.hasGlyph(c.toString())` holds for every `c` in `"ÉÈÊÀÇÛÔŒéèêàçûôœ—"`.
  - **Review Focus 3**, `sizes stop at their ceiling`: for every style, `size(style, 1f).value == base(style)`, `size(style, 2f).value <= max(style)`, and `size(style, 0.85f).value <= base(style)`.
  - `large font scales stop the tilt`: `accessible(1.3f)` is false; `accessible(1.5f)` and `accessible(2f)` are true.
  - `the licences ship`: `context.assets.open("licenses/SpaceMono-OFL.txt")` reads a first line starting "Copyright 2016 The Space Mono Project Authors"; Courier Prime the same with "Copyright 2015".
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates; `npm run lint --workspace=@pbbls/web` stays green (the credits page is markdown only).
- [ ] **Step 5: Commit** `feat(android): bundle the day tags' faces and credit them` (+ Co-Authored-By).

### Task 13: The marks, words and shapes of a day

**Files:**
- Create: `features/path/spine/daytag/DayTagMarks.kt`, `features/path/spine/daytag/DayTagWords.kt`, `features/path/spine/daytag/DayTagShapes.kt`
- Test: `features/path/spine/daytag/DayTagMarksTest.kt`, `DayTagWordsTest.kt`, `DayTagShapesTest.kt`

**Interfaces:**
- Consumes: `UuidHash.fnv1a(text: String): Long` (`core/common`, FNV-1a over UTF-16 units, 32-bit), `DayDates.weekdayDay` (Task 5).
- Produces:
  ```kotlin
  /** A day's marks, all from its date (iOS DayTagMarks): the same day always looks the same. */
  internal data class DayTagMarks(val seed: ULong) {
      companion object { fun of(date: LocalDate): DayTagMarks }   // key "$year-$month-$day" (no padding); seed = fnv1a(key) shl 32 or fnv1a(key.reversed())
      fun tilt(range: Double): Double                              // SplitMix64(seed xor 0x7417)
      fun drifts(count: Int, amplitude: Float, salt: ULong): List<Float>   // seed xor (0xD21F xor salt)
      fun inks(count: Int, low: Double): List<Double>              // seed xor 0x1A4C
      fun cuts(slant: Float): TapeCuts                             // seed xor 0xC075
      fun tear(teeth: Int, depth: Float, salt: ULong): List<Float> // seed xor (0x7EA2 xor salt); max(teeth, 1) + 1 values
  }
  internal data class TapeCuts(val leadingTop: Float, val leadingBottom: Float, val trailingTop: Float, val trailingBottom: Float) {
      companion object { val STRAIGHT: TapeCuts }
  }
  internal object DayTagWords {
      /** embossed: uppercased; typed and corners: first letter capitalised; masking: as the locale writes it. */
      fun words(style: DayTagStyle, date: LocalDate, locale: Locale): String
      fun capitalizedFirst(text: String, locale: Locale): String
  }
  /** Tape with cut ends (iOS CutTapeShape), torn tape (TornTapeShape), a photo corner (PhotoCornerShape). */
  internal class CutTapeShape(val cuts: TapeCuts) : Shape
  internal class TornTapeShape(val leading: List<Float>, val trailing: List<Float>) : Shape
  internal class PhotoCornerShape(val corner: Corner) : Shape   // enum class Corner { TOP_START, TOP_END, BOTTOM_START, BOTTOM_END }
  ```
  - SplitMix64 is a private copy inside `DayTagMarks.kt` of iOS's `SplitMix64` (`next()`, `nextUnit() = (next() shr 11) × 2⁻⁵³`), seeded with the raw `ULong`. `core/common/SeededGenerator` cannot be reused: it seeds through `fnv1a(String)`.
  - The order of draws in `tilt` and `cuts` is iOS's exactly. `tilt`: magnitude first, then the sign (`< 0.5` → negative). `cuts`: leadingTop flag, trailingTop flag, lead, trail.
  - Shapes: port the paths from `DayTagShapes.swift` point for point.

- [ ] **Step 1: Write the failing tests:**
  - `DayTagMarksTest`, golden values from a line-by-line Python port of the Swift. If Kotlin disagrees, diff the Kotlin against `DayTagMarks.swift` before touching a golden:
    - `DayTagMarks.of(2026-12-14).seed == 0xBE2119B9000A5CB9uL`; `of(2026-12-15).seed == 0xBD21182688A5E6A4uL`.
    - For 2026-12-14:
      - `tilt(1.6)` ≈ `-0.7465210644282441` (1e-12);
      - `drifts(3, 0.7f, 1uL)` ≈ `[-0.2008864, 0.6607957, -0.0389494]` (1e-6);
      - `inks(3, 0.72)` ≈ `[0.9952410230959144, 0.980300915829039, 0.8559398737676861]`;
      - `cuts(3f)` ≈ `TapeCuts(0f, 1.6584753f, 0f, 2.1275345f)`;
      - `tear(6, 4f, 1uL)` ≈ `[2.0052633, 2.7940831, 1.8937862, 2.2196708, 2.2052472, 2.5497528, 1.1828516]`.
    - For 2026-12-15: `tilt(1.6)` ≈ `0.8621761274026314`; `cuts(3f)` ≈ `TapeCuts(0.7813150f, 0f, 0f, 0.3894641f)`.
    - iOS `DayTagTests` verbatim:
      - `stable across hours`: the marks of a `LocalDate` do not depend on time, so assert `of(d) == of(d)` and also derive `d` from 07:00 and 23:59 `ZonedDateTime`s in Paris;
      - `distinct days`: Monday's and Tuesday's tilts differ;
      - `bounds over 60 days` from 2026-01-01: `abs(tilt(2.0))` in `[0.4, 2]`, every `drifts(12, 0.7f, s)` within ±0.7, `inks(12, 0.72)` in `[0.72, 1]`, `tear(6, 4f, s)` has 7 values in `[0, 4]`, and `cuts(3f)` has the min of each end's pair 0 and every value ≤ 3;
      - `counts`: `drifts(0, …)` is empty, `inks(-1, …)` is empty, `tear(0, …)` has 2 values.
  - `DayTagWordsTest` (Robolectric for ICU; ICU rule):
    - embossed fr 2026-12-14 → `"LUNDI 14"`; embossed en 2026-12-16 → `"WEDNESDAY 16"`;
    - typed fr 2026-12-14 → `"Lundi 14"`; typed en → `"Monday 14"`;
    - corners fr 2026-12-16 → `"Mercredi 16"`;
    - masking fr 2026-12-14 → `"lundi 14"`; masking en → `"Monday 14"`;
    - `capitalizedFirst("élan vital", fr) == "Élan vital"`; `capitalizedFirst("", fr) == ""`.
  - `DayTagShapesTest`: each shape's `createOutline(Size(100f, 20f), Ltr, Density(1f))` is a `Outline.Generic` whose path bounds lie within `[-0.01, 100.01] × [-0.01, 20.01]`. `CutTapeShape(TapeCuts.STRAIGHT)` has bounds exactly `Rect(0f, 0f, 100f, 20f)`.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates.
- [ ] **Step 5: Commit** `feat(android): a day's marks, words and tape shapes from its date` (+ Co-Authored-By).

### Task 14: The four tags, drawn once, on the day line

**Files:**
- Create: `features/path/spine/daytag/{DayTag,EmbossedTag,TypedTag,CornersTag,MaskingTag,DayTagGrains}.kt`
- Modify: `features/path/spine/DayLine.kt` (the label becomes `DayTag`), `features/path/spine/SpineWeek.kt` (gains `dayTag: DayTagStyle = DayTagStyle.EMBOSSED`, passed to `DayLine`), `SpineWeekScreenshots.kt` (a new `DayTagScreenshots` group: four styles × paper/night × en/fr × font scale 1/2).
- Test: `features/path/spine/daytag/DayTagTest.kt`

**Interfaces:**
- Consumes: Tasks 12–13; stack 1's `ObjectGrain`, `DrawScope.drawObjectGrain(kind, clip, night)`, `ObjectShadowLayer`, `room(layers, u, extra)`, `DrawScope.drawObjectCastShadows`, `ObjectFrame`, `Modifier.objectRaster(room)`, `ObjectInsets`, `PebblesTheme.spine.colors.isNight`.
- Produces:
  ```kotlin
  /** A day's label in its material (iOS DayTag): silent for TalkBack (the DayLine speaks), one raster, no motion. */
  @Composable internal fun DayTag(date: LocalDate, style: DayTagStyle, modifier: Modifier = Modifier)
  internal object DayTagGrains { fun of(style: DayTagStyle): Set<ObjectGrain> }   // EMBOSSED→PLASTIC; TYPED, CORNERS→PAPER; MASKING→FIBRE
  internal object DayTagRoom { fun room(width: Float, height: Float, degrees: Float, shadows: List<ObjectShadowLayer>): ObjectInsets }
  ```
  Each tag ports its Swift file value for value: the shadow layers, paddings, drift amplitudes (embossed 0.045, typed 0.03), inks low 0.72, cut slants (embossed 0.2 × size, typed 0.16 × size), tear (6 teeth, depth 0.13 × size), corner leg 0.56 × size and outset 0.12 × size, and each palette entry.
  - `DayTag` reads `LocalDensity.current.fontScale` before it enters `ObjectFrame`, sizes its type by `DayTagType.size(style, fontScale)`, and rotates by `marks.tilt(range)` unless `DayTagType.accessible(fontScale)`.
  - It is drawn through `drawWithCache` + `Modifier.objectRaster(DayTagRoom.room(...))` and `clearAndSetSemantics {}`.
  - The tag's words are pinned LTR (a printed marking).
  - `PathViewModel.objectGrains` adds `DayTagGrains.of(path.dayTagStyle)` when `path.layout == OPEN`.

- [ ] **Step 1: Write the failing tests** (`DayTagTest`, Robolectric NATIVE, `PebblesTestHarness`):
  - `grains by material`: `of(EMBOSSED) == setOf(PLASTIC)`, `of(TYPED) == setOf(PAPER)`, `of(CORNERS) == setOf(PAPER)`, `of(MASKING) == setOf(FIBRE)`.
  - `the tag is silent; the line speaks`: on an open `DayLine` with a tag, there is exactly one node with `contentDescription` = the long date, and no node carries the tag's words (`DayTagWords.words(...)`) as text.
  - **Review Focus 3**, `no tilt at a large font scale`: a test seam (`DayTag`'s `graphicsLayer.rotationZ` read through `SemanticsMatcher`, or an `internal fun dayTagRotation(date, style, fontScale): Float` the composable uses) is 0 at fontScale 2 and equal to `DayTagMarks.of(date).tilt(1.6).toFloat()` at 1 for embossed.
  - `room covers the turn`: `DayTagRoom.room(100f, 20f, 0f, emptyList())` has every side ≤ 1; at 2° `top ≥ 100 × sin(2°) / 2` (1.745).
  - `nothing runs at rest`: after composition and `mainClock.advanceTimeBy(1000)`, `mainClock` reports no pending frame (`composeTestRule.mainClock.autoAdvance = false`; `waitForIdle` returns without advancing).
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates. Emulator: the four tags against the iOS screenshots of PR #1812, in fr, at font scale 2, and in dark.
- [ ] **Step 5: Commit** `feat(android): label each day of the open path with a material tag` (+ Co-Authored-By).

### Task 15: The Day labels setting

**Files:**
- Modify: `features/profile/SettingsContent.kt`:
  - `SettingsPathSection` gains `dayTag` and `onDayTagChange`.
  - `SettingsDeviceChoices` gains `dayTagStyle`.
  - `SettingsActions` gains `onDayTagStyleChange`.
- Modify: `SettingsViewModel.kt`, `SettingsScreen.kt`, `features/path/PathViewModel.kt` (`val dayTagStyle: DayTagStyle get() = path.dayTagStyle`), `features/path/PathScreen.kt` (passes it to `SpineWeek`), `SettingsScreenshots.kt`, `res/values*/strings.xml`.
- Test: `features/profile/SettingsPathSectionTest.kt` (extend)

**Interfaces:**
- Consumes: Tasks 1, 2, 14; the radio-row pattern of `ReportScreen.kt` `ReasonItem`: `SegmentedListItem(selected = …)`, `role = Role.RadioButton`, and a trailing `RadioButton(onClick = null)`.
- Produces:
  ```kotlin
  @Composable internal fun SettingsPathSection(
      layout: PathLayout, dayTag: DayTagStyle, onLayoutChange: (PathLayout) -> Unit, onDayTagChange: (DayTagStyle) -> Unit,
      modifier: Modifier = Modifier,
  )
  ```
  When `layout == OPEN`, the group adds four radio rows under a "Day labels" `ListGroupHeader`, in enum order, with a footer under them. Under the rail, the rows and the footer are absent.

  Strings (iOS; the footer reads "phone", as `settings_home_footer` does):

  | Key | en | fr |
  |---|---|---|
  | `settings_path_day_labels` | Day labels | Étiquettes des jours |
  | `settings_path_day_embossed` | Embossed tape | Ruban gaufré |
  | `settings_path_day_typed` | Typed strip | Bande tapée |
  | `settings_path_day_corners` | Photo corners | Coins photo |
  | `settings_path_day_masking` | Masking tape | Ruban de masquage |
  | `settings_path_footer` | How each day is labelled on the Path, on this phone. | Comment chaque jour s\'annonce sur le Chemin, sur ce téléphone. |

- [ ] **Step 1: Write the failing tests** (extend `SettingsPathSectionTest`):
  - `day labels show only when open`: with `OPEN`, "Day labels", the four names and the footer exist, and "Embossed tape" is selected. With `RAIL`, none of them exists.
  - `a tap chooses masking`: click "Masking tape" → the state is `MASKING` and that row `assertIsSelected()`.
  - `each row is one radio for TalkBack`: the "Typed strip" node has `Role.RadioButton` and no child with its own click action.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS; gates. Emulator: change the style in Settings and return to the Path; the tags change with no restart.
- [ ] **Step 5: Commit** `feat(android): choose the day labels in settings` (+ Co-Authored-By).

### Task 16: Stack end: measures, decision log, map

**Files:**
- Create: `apps/android/baselineprofile/src/main/kotlin/app/pbbls/android/baselineprofile/PathScrollBenchmark.kt`
- Modify: `docs/decisions/log.md` (one entry), `apps/android/CLAUDE.md` ("Path rendering": the two layouts, `SpineSlot`, `DayLine`/`DayTag`, `MarkPrint`; one line each)

**Interfaces:**
- Consumes: `PebblesJourney.kt` (`ensureSignedIn(testAccount())`, `awaitLanding()`, `browsePath()`), `MacrobenchmarkRule`, `FrameTimingMetric`, `CompilationMode.Partial(BaselineProfileMode.Require)`, as `StartupBenchmark` does.
- Produces: `class PathScrollBenchmark { @Test fun scrollPath() }`, five iterations of signing in, landing, opening the Path and flinging its current week down and up three times (`browsePath()`), measuring `FrameTimingMetric`.

- [ ] **Step 1: Weight measures.** Run each on the Pixel 7 AVD, or on the maintainer's Pixel 8 if the coordinator offers it:
  - The scroll, measured twice: once on this stack's tip (open, objects, tags) and once on the base of part 1 (rail, today's cards). The command is `(cd apps/android && ./gradlew :baselineprofile:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=app.pbbls.android.baselineprofile.PathScrollBenchmark)`.
  - It needs `BENCHMARK_EMAIL`/`BENCHMARK_PASSWORD` for a test account whose current week is dense: at least one day with eight moments of mixed models. Never use a real person's account, and never enter a password yourself if none is in the environment.
  - Without them, fall back to the debug Spine Lab's dense week (Task 6): `adb shell dumpsys gfxinfo app.pbbls.android reset`, three flings, then `dumpsys gfxinfo app.pbbls.android`, on the open and the rail layouts. Record the janky-frame percentage and p50/p90/p99. Say in the PR which method ran.
  - APK delta: `assembleRelease` (or `bundleRelease`) size on the part-1 base versus the stack tip, with `ls -l` and `apkanalyzer apk file-size`. The two fonts alone add about 40 KB.
  - Pass if the open layout's p90 frame time is within 10 % of the rail's and nothing animates at rest (Layout Inspector's recomposition counts at rest are 0). Otherwise stop and report the numbers to the coordinator; do not tune blindly.
- [ ] **Step 2: Decision log.** Append one entry, `## 2026-12-2x — Android draws the Path as objects, open by default, with day tags (#1813)`. It covers:
  - the open layout's default and measures, as iOS;
  - the rail kept LTR while the open layout mirrors;
  - the held card drawing the object before stack 4 changes the page (the leaf and the turn footer kept, the verso in its own shell);
  - MarkPrint replacing the Android card print that iOS's print was ported from;
  - the day tags' faces credited on the web credits page, which is the licence list Android's Settings opens;
  - the `fontScale ≥ 1.5` threshold standing in for iOS's accessibility sizes;
  - the measured numbers from Step 1.

  No new row goes in the divergence table: the spec's table already covers the stock Settings rows and the hand-drawn objects. Check `apps/android/CLAUDE.md` and add a row only if a builder call above is a real platform divergence.
- [ ] **Step 3: Arkaik.** Only through the `arkaik-mcp` tools; if they are unavailable, say so and stop that step. Never touch `docs/arkaik/bundle.json`. Check that the Android Path and held-card views and the acceptances of #1813 are at `development` (the coordinator moves them at the stack's start); if not, `update_node` them to `development`. Never set `live`.
- [ ] **Step 4: Emulator pass** against the iOS boards and the iPhone screenshots of PRs #1806–#1812. On the open Path with each of the four tags, check:
  - the calendar tap;
  - a bare moment's flight and a completion's MarkPrint;
  - the rail setting;
  - fr, font scale 2, dark, and TalkBack on the calendar and a day line.

  Note in the PR what still differs.
- [ ] **Step 5: Gates** for the whole stack at its tip, plus `npm run lint --workspace=@pbbls/web` (the credits page).
- [ ] **Step 6: Commit** `docs(android): measure the open path and log its decisions` (+ Co-Authored-By).

---

## Self-review notes

- **Spec coverage, stack 3:**

  | Spec bullet | Tasks |
  |---|---|
  | Layout setting | 1, 2 |
  | Rail with objects | 3 |
  | Open layout (port of `SpineObjectRow`, `DayLine`, calendar) | 5, 6, 7, 8 |
  | Every moment an object, entry only for a stored classic with no photo | 3, 5 |
  | Opening and flight with the object's frame | 3, 4, 9 |
  | A bare moment's object at the top of its page | 9 |
  | MarkPrint, recto up, reduce motion cuts | 10, 11 |
  | The old print goes | 11 |
  | Day tags, setting, faces, licences, TalkBack | 12, 13, 14, 15 |
  | Weight (dense week's scroll, APK delta) | 16 |
  | Decision log, Arkaik, device pass | 16 |

- **Names used across tasks:**
  - `PathLayout`, `DayTagStyle`, `PathPreferences` (1)
  - `SpineSlot`, `slotWidth`, `CardFlight.spineCardFlies(drawsObject)` (3)
  - `PebbleCard(markLanding)` (4)
  - `OpenLayout`, `WeekRow`, `WeekItems.indexOfDay`, `DayDates` (5)
  - `DayLine(focusRequester)`, `SpineObjectRow`, `SpineWeek(layout, dayTag)` (6, 14)
  - `WeekCalendar.cells`, `WeekCalendarCell.target: Int?`, `WeekCalendarCopy.day` (7)
  - `WeekCalendarView(onGo)` (8)
  - `BareObject`, `BareMomentBlocks` (9)
  - `MarkPrintMotion`, `PrintStart`, `MarkPrintState`, `markPrintObject`, `markPrintViewport` (10)
  - `MarkPrint`, `PrintSlot` (11)
  - `DayTagType`, `DayTagPalette` (12)
  - `DayTagMarks`, `TapeCuts`, `DayTagWords` (13)
  - `DayTag`, `DayTagGrains`, `DayTagRoom` (14)
- **Not in this stack:** the verso, the turn and the face plumbing in `CardFlight` (stack 4); "Not a pebble yet" and the place block (stack 4's empty pebble block); polarity words (stack 4).
