# Android moment objects, stack 4 (The opened page and the pebble block) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The opened moment page on Android loses its verso and its turn. The date moves into the top app bar and Share into the ⋯ menu. Under the object the page reads sharing, note, voice, collections, then a moulded-pulp **pebble block** (stone, emotion, domains, polarity, intensity). On a bare moment the same block shows empty, with its questions, above "Make it a pebble". Polarity reads Positive / Neutral / Negative everywhere on Android.

**Architecture:** Pure logic first, in `features/path/card/block/logic/`: what each cell says (`PebbleBlockContent`, `PebbleBlockWords`), which figure gets ink (`BlockFigures`), the emotion ink and its contrast (`BlockRGB`, `BlockInk`), the seal outline (`WaxSealGeometry`), the box metrics (`PebbleBlockLayout`), the page order (`features/path/card/logic/PageBlocks`). Materials (pulp, wax) are palettes under `core/designsystem/objects/`, as stack 1 put every material. Composables sit in `features/path/card/block/`, one per cell, so a cell can become tappable later without touching its neighbours. Seals render once per (domain, glyph, size) into a memoised `ImageBitmap`; the pulp uses stack 1's fibre grain tile. The stack adds the block *before* it removes the verso, so no merged part hides a pebble's emotion, domains or collections. The verso and the turn go in part 4, the header in part 5, as iOS #1806 → #1810 did.

**Tech Stack:** Kotlin, Jetpack Compose (BOM material3 1.5, `CenterAlignedTopAppBar`), `android.icu` date skeletons, JUnit 4 + Robolectric (`@GraphicsMode(NATIVE)`), Compose Preview Screenshot Testing (renders on demand), Hilt, Navigation 3, `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md` (section "Stack 4", and "Where Android differs on purpose"), bound by `docs/superpowers/specs/2026-12-19-ios-pebble-block-design.md` and the decision log entry "2026-12-19 — Polarity is named positive, neutral, negative (iOS first)". iOS reference code on `main` at `ddcec3188`: `apps/ios/Pebbles/Features/Path/Card/` (`HeldCardPage.swift`, `HeldCardPageBlocks.swift`, `MomentPageBlocks.swift`, `BareMomentPage.swift`, `CardTopBar.swift`, `CollectionsLine.swift`, `HeldCardMenu.swift`, `Block/*`, `Logic/{PageBlocks,CardDateline,PebbleBlockContent,PebbleBlockWords,BlockFigures,BlockInk,PulpPalette,PebbleBlockLayout,WaxSealGeometry}.swift`), `Path/Models/Valence.swift`; iOS tests `apps/ios/PebblesTests/PolarityWordsTests.swift`, `PebblesTests/Card/{PebbleBlockContentTests,BlockInkTests,PebbleBlockLayoutTests,WaxSealTests,PageBlocksTests,CardDatelineTests,HeldCardMenuTests}.swift`. The iOS plan `docs/superpowers/plans/2026-12-19-ios-pebble-block.md` explains the iOS part boundaries this stack keeps.

## Parts of this stack (bottom to top)

Issue #1814, milestone M64 · New Path. Part 1 branches from the tip of stack 3; each later part from the part below. Every branch carries `-android` (Vercel deploy quota).

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1814-android-polarity-words` | `feat(android): polarity reads positive, neutral, negative` | 1 |
| 2 | `feat/1814-android-pebble-block` | `feat(android): the pebble block on a pebble's page` | 2, 3, 4, 5, 6 |
| 3 | `feat/1814-android-empty-block` | `feat(android): the empty pebble block on a bare moment` | 7 |
| 4 | `feat/1814-android-no-turn` | `feat(android): the opened card no longer turns` | 8, 9 |
| 5 | `feat/1814-android-page-header` | `feat(android): the opened page's header, order and sharing` | 10, 11 |
| — | (on part 5) | | 12 (stack end) |

**Two moves away from iOS's boundaries, both forced by Android's code.** (a) Android prints the moment's words and dateline on the card's leaf (`CardLeaf`), not on the page: the words move to the page's note row in part 2 (where the page rows first appear), the dateline leaves with the leaf in part 5 (when the header takes the date). (b) Android's privacy lives only in the card's footer (`CardFooter`), which part 4 deletes with the turn: the sharing row lands in part 4, not part 5, so no part ships a pebble page that hides who can see it.

**What stacks 1–3 hand this stack** (read their plans' Interfaces blocks before Task 2; if a name below differs from what merged, use the merged name and say so in the PR body):
- Stack 1 (`docs/superpowers/plans/2026-12-20-android-moment-objects-stack1-objects.md`): `ObjectMaterials.hex(rgb: Long, alpha: Float = 1f): Color` and `Color.dimmed(night)` (`core/designsystem/objects/ObjectMaterials.kt`); `ObjectGrain.FIBRE`, `ObjectGrainTiles.prewarm(kinds)`, `DrawScope.drawObjectGrain(kind, clip: Path?, night: Boolean)` (`features/path/objects/forms/`); `CassetteLayout.luminance(red: Float, green: Float, blue: Float): Float` and `CassetteLayout.contrast(a: Float, b: Float): Float` (`features/path/objects/cassette/CassetteLayout.kt`); `MomentObjects`, `MomentObjectDrawings.of(spec)`, `MomentObjectForm.OPENED`, `MomentObjectContext`, `MomentObjectSnapshot`, `ObjectSizes.openedWidth(available)`; the SplitMix64 generator the grain uses.
- Stack 2 (`docs/superpowers/plans/2026-12-20-android-moment-objects-stack2-choosing.md`, Task 7): `PebbleDetailContent(…, onChangeCard: () -> Unit = {}, …)` and `DetailTopBar(…, onChangeCard: () -> Unit)`, a `DropdownMenuItem` reading `R.string.path_objects_change_card` after Edit pebble, pebble only, calling `viewModel.openCardChoice(ratio)`; its menu test `features/path/PebbleDetailMenuTest.kt`; `MomentObjectSnapshot.from(detail: MomentDetail, ratio: Float?)` and `MomentObjects.resolve(slug: String?, snapshot)` in `features/path/objects/logic`.
- Stack 3 (`docs/superpowers/plans/2026-12-20-android-moment-objects-stack3-open-path.md`), names to use exactly:
  - Task 3: `SpineSlot(moment, palette, soulsById, personsOrder, aspect, column, zone, onOpen: (PathMoment) -> Unit, onRequestDelete, modifier, ratioOverride)` (no face) and `CardFlight.spineCardFlies(drawsObject: Boolean)`; `heldCardFlies(showing, printing, leaving)` and `placeholderFor(momentId, requested)` are left for this stack. Task 6: `SpineObjectRow(…, onOpen: (PathMoment) -> Unit, …)`, whose open `SpineWeek` branch calls the screen's `onOpen(moment, CardFace.RECTO)`; the rail's stone (`SpinePebble`) still opens VERSO after `StoneMotion.OPEN_DELAY_MS`.
  - Task 4 (the stopgap this stack removes): `PebbleCard(/* today's parameters */, markLanding: Float = 1f)` and `SpineCardFace(…, markLanding: Float = 1f)`. A classic keeps `SpineCardShell` + `CardRecto` + `CardLeaf` + `TurnFooter`; any other model draws its object (`form = OPENED`, `ObjectSizes.openedWidth(maxWidth)`, `markLanding`, `sharedCardBounds(detail.id, enabled = flies)` on the object node) with `CardLeaf` under it, the `TurnFooter` kept and the verso in its own `SpineCardShell` at the object's width.
  - Task 9: `BareObject(detail, ratio, soulsById, modifier)`; `BareMomentBlocks(detail, onComplete, hasDraft, onAddWords: (() -> Unit)?, voice: (@Composable (VoiceNote) -> Unit)?, zone, modifier)` (words, voice, then the place: `bare_place_kicker`, `bare_place_body`, `bare_place_started`, Make it a pebble / Continue, Add a few words); `BareMomentPage(detail, ratio, soulsById, onComplete, zone, hasDraft, onAddWords, voice, modifier, objectModifier)` = `BareObject` over `BareMomentBlocks`; `GhostStone` in `card/GhostStone.kt` (`ValenceFan` reads it: keep).
  - Tasks 10–11: `MarkPrintMotion` (`bareBlocksOut`, `pebbleBlocksIn`, …), `PrintStart.cutsShort`, `MarkPrintState` (`progress`, `crossfade`, `done`, `play(reduceMotion)`), `Modifier.markPrintObject/markPrintViewport`, `PrintSlot`, and `MarkPrint(state, unsealed: @Composable () -> Unit, sealed: @Composable (markLanding: Float) -> Unit, bareBlocks: @Composable () -> Unit, pebbleBlocks: @Composable () -> Unit, modifier)`. In `PebbleDetailContent`, `print: MarkPrintState?` replaced `completion`; `sealed` = `PebbleCard(…, requestedFace = RECTO, markLanding = mark(t))`; `bareBlocks` = `BareMomentBlocks`; `pebbleBlocks` = `CardPageVoice`. `printedOver`/`printedRequest` are gone; `printingFor`, `cutShort` and `ANNOUNCE_HOLD_MS` stay. At `done` the object node is a polite live region for `ANNOUNCE_HOLD_MS`. `CardCompletion*` is deleted.

## Global Constraints

- **Decisions taken, not to reopen** (Android spec Stack 4, iOS block spec): page order header / object / sharing / note / voice / collections / pebble block; sharing = visibility glyph + grade in small caps, no sentence, TalkBack reads label + ". " + explanation; no sharing row on a bare moment; the block's two equal columns, the stone in its oval hollow left two rows tall with no label, Émotion, Domaines (wax seals in round hollows, the name under each, three at most: a payload with more shows its first three), bottom band Polarité | Intensité with three curves (smooth bell / flat line with a dot / sharp V, positive on top) and three figures (flat pebble / menhir / dolmen on a pressed ground line); one grammar in every cell (small-caps label, Ysabeau italic lowercase value); one colour, the emotion's ink, on the emotion's name, the chosen curve and the chosen figure, every other value in the pulp's plain ink; light and dark pulp; each cell one TalkBack node reading "label, value", figures decorative; the box grows with font scale and never truncates; pulp, hollows and seals drawn once and cached (seals per domain); nothing animates at rest.
- **Words.** Polarity: Positive / Neutral / Negative, « Positif / Neutre / Négatif ». Intensity: of the day / of the week / of the month, « du jour / de la semaine / du mois » (never « de l'année »). Questions: which one? / which ones? / which way? / from when? / A stone, « laquelle ? / lesquels ? / quel sens ? / de quand ? / Une pierre ». Labels: Emotion / Domains / Polarity / Intensity, « Émotion / Domaines / Polarité / Intensité ». Announce: Your pebble / « Ton galet ». French says « galet », never « caillou ».
- **Stored values never change:** `lowlight` / `neutral` / `highlight`, `ValencePolarity.LOWLIGHT…HIGHLIGHT`, `Valence.*`, asset and resource *names* (`valence_highlight` keeps its name; only its value changes). The stones' material words (`path_spine_stone_*`: gem, river pebble, lava stone) are not polarity words and stay. No schema, RPC or payload change.
- **No red.** The emotion ink is the emotion's own colour; errors stay orange.
- **Pulp palettes (iOS `PulpPalette`, verbatim):** light face `0xDED6C6`, hollow `0xD3CBBB`, lip `0xE9E3D6`, shade `0xB9B09E`, groove `0xC6BDAA`, wall `0x9E9480`, ink `0x3B342B`, muted `0x5A5247`; dark face `0x34363A`, hollow `0x2C2D2F`, lip `0x3F4146`, shade `0x1F2022`, groove `0x252628`, wall `0x141516`, ink `0xE6E1D8`, muted `0xB5B0A7`. Night is `PebblesTheme.spine.colors.isNight`. The pulp is not `dimmed`: it has its own dark palette.
- **Box metrics (iOS `PebbleBlockLayout`, in dp):** gap 7, row 86, band 64, cell padding 10, hollow radius 12, box radius 16, seal hollow 37, seal 33, curve 30 × 19, curve pitch 13, figure box 22 × 22, figure gap 6, large-stone share 0.8, size shares small 0.58 / medium 0.72 / large 1, oval share 0.92, oval aspect 0.84, stone in oval 0.95, shadow radius 6, shadow y 3, shadow black 0.14 (day) / 0.45 (night). The box takes the page column (`CardLayout.cardWidth(maxWidth)`); heights are minimums.
- **Type (iOS `SpineType`):** `blockLabel` Ysabeau 10 sp / 650 / tracking 0.18 em / small caps; `blockValue` Ysabeau 13 sp / 400 / italic; `blockDomain` Ysabeau 11 sp / 400 / italic. Labels stop growing at font scale 1.35 (iOS: xxxLarge); values grow to Android's 2.0. At font scale ≥ 1.5 (iOS: accessibility sizes) the polarity curves and the intensity figures stand under the words instead of beside them.
- **Android conventions** (`apps/android/CLAUDE.md`): stock Material 3 chrome around the hand-drawn block (top app bar, menu, buttons); `features/path` names no colour, corner or font size (`ThemeLiteralsTest`): materials in `core/designsystem/objects/`, type in `SpineTypography`, Path-only geometry as named constants in `PebbleBlockLayout`; `core` never imports `features` (Konsist); dispatchers injected; `runCatchingCancellable`; `android.util.Log` tag `"pebble-block"` on every failure path; no empty catch.
- **Two HWUI facts:** no `BlendMode.DstIn` draw inside a `CompositingStrategy.Offscreen` layer; a Robolectric NATIVE pixel test is a guard, not a proof of HWUI. Shadows are `BlurMaskFilter` paints, never `Modifier.blur`/`RenderEffect`.
- **Deleting:** delete only code with no caller left in `app/src/main`, `app/src/debug` and `app/src/screenshotTest` (`git grep -n '<Name>' apps/android/app/src` before each deletion). A test is not a caller: delete the tests of deleted code with it. **Android Lint's `UnusedResources` is a gate**: a string whose last reader goes is deleted in the same part, from both `values/` and `values-fr/`. Never `updateLintBaseline` to hide a finding you introduced. No refactor this plan does not name; mention anything worth improving in the PR body.
- **Strings** in `res/values/strings.xml` and `res/values-fr/strings.xml`, inserted as text at the right place (never a whole-file rewrite), wording from iOS's catalogue; `LocalizationParityTest` keeps en/fr parity.
- **Dates** through `android.icu.text.DateFormat.getInstanceForSkeleton(skeleton, locale)` with its `timeZone` set from the `ZoneId`, as stack 1 does. A test asserts iOS's expected string first; if Robolectric's ICU differs only in locale data (a comma, a space), keep the Android output as the expectation, write iOS's beside it as `// iOS: "…"`, and list it in the PR body. Never change a format to imitate Apple's data.
- **Data safety: no change** (a presentation change on data already collected); every PR body says `Data safety: no change`. No Kritik finding id and no `## Lab Note` in any PR body. Bodies: `Part of #1814` on parts 1–4, `Resolves #1814` on part 5.
- Commits: conventional, lowercase, scope `android`, one logical change each, every message ending with the line `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Commit or push only when the coordinator says so; never merge.

**Gates** (every task, from the repo root; `ANDROID_HOME` must be exported or the scripts silently no-op):

```bash
export ANDROID_HOME=$HOME/Library/Android/sdk
(cd apps/android && ./gradlew :app:testDebugUnitTest --tests '<the task’s test classes>')   # the task's own tests
npm run lint --workspace=@pbbls/android      # ktlintCheck
npm run test --workspace=@pbbls/android      # testDebugUnitTest (includes Konsist, ThemeLiteralsTest, LocalizationParityTest)
npm run build --workspace=@pbbls/android     # assembleDebug
(cd apps/android && ./gradlew lint compileDebugScreenshotTestKotlin)   # Android Lint gate + previews compile (CI runs both)
```

Expected: every command exits 0; `./gradlew lint` reports no new finding. For a device or emulator run, copy `apps/android/secrets.properties` from the main checkout into the worktree first (gitignored; the APK crashes at launch without it).

## Review Focus

The inputs most likely to bite a person that the ported iOS tables do not cover, each pinned by a test in its owning task:

1. **The reference domains arrive after the moment** (`LocalReferenceDataService.current.domains` still empty, or a domain without strokes): the seal draws without its glyph, then re-renders once with it; a stale glyph-less seal never stands in for the real one, and the box does not change height. Pinned by `glyphArrivingLaterRendersAfresh` (Task 4) and `domainsWithoutReferenceKeepHeight` (Task 5).
2. **Long domain names at font scale 2 in French** (three unmapped domains named « développement personnel », « santé mentale », « vie de famille »): names wrap centred under each seal, never truncated; the box grows; seals and figures keep their size. Pinned by `largestFontNeverTruncates` (Task 5).
3. **No palette, or a bad one** (palette cache miss → `palette == null`; a hex `"#+1234F"` that `UInt32` parsing would accept): the emotion ink falls back to the pulp's plain ink, nothing crashes, every value still reaches 4.5:1. Pinned by `nilPaletteInksPlain` and `malformedHexInksPlain` (Task 3).
4. **A back stack saved before part 4** (a `PebbleDetail` key carrying `"face":"VERSO"` and `"request":3`, restored after process death): it restores the page at rest. Pinned by `aDetailKeySavedWithAFaceStillRestores` (Task 8).
5. **The header at font scale 2 with a long French date** (« Mer. 30 sept. 2026 · 20:30 »): the title wraps to two centred lines, never runs under back or ⋯, both keep their 48 dp targets. Pinned by `headerAtLargestFontWrapsBetweenTheButtons` (Task 11).

---

## Part 1 — Polarity words (`feat/1814-android-polarity-words`)

### Task 1: Rename the polarity across Android

**Files:**
- Modify: `apps/android/app/src/main/res/values/strings.xml`, `res/values-fr/strings.xml` (values of `valence_highlight`, `valence_lowlight`, `valence_help_line_2`, `achievements_ceremony_six_firsts_body`; the two XML comments that quote "Highlight of my month" and "Lowlight and highlight reuse…" reworded)
- Modify: comments naming the old words in `features/path/valence/ValenceWord.kt`, `ValenceFan.kt`, `core/designsystem/PebblesHandTypography.kt` (words only, no code change)
- Modify: `docs/decisions/log.md` (append one entry)
- Test: create `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/valence/PolarityWordsTest.kt`; modify `ValenceCopyTest.kt` (the four old expectations) and `features/achievements/sheets/ExplorerSheetTest.kt` (`"Lowlight, Gym, finally"` → `"Negative, Gym, finally"`)

**Interfaces:**
- Produces: resource *values* only. Every reader of `R.string.valence_highlight` / `valence_lowlight` (`PebbleForm`, `ValenceWord`, `AchievementsCopy` stone kinds, the fan's TalkBack "Week event, Positive") picks up the new words with no code change.

| key | en | fr |
|---|---|---|
| `valence_highlight` | Positive | Positif |
| `valence_neutral` | Neutral (unchanged) | Neutre (unchanged) |
| `valence_lowlight` | Negative | Négatif |
| `valence_help_line_2` | Left to right: negative, neutral, positive. | De gauche à droite : négatif, neutre, positif. |
| `achievements_ceremony_six_firsts_body` | Small, medium and large; negative, neutral and positive. | Petit, moyen et grand ; négatif, neutre et positif. |

- [ ] **Step 1: Write the failing test** `PolarityWordsTest` (parse both `strings.xml` files as `ValenceCopyTest.strings(path)` does):
  - `polarity words read positive neutral negative`: en `valence_lowlight, valence_neutral, valence_highlight` == `["Negative", "Neutral", "Positive"]`; fr == `["Négatif", "Neutre", "Positif"]`.
  - `the help line and the six firsts name them`: the four strings of the table above, exactly.
  - `no old polarity word survives`: for every `<string>` and `<plurals>`/`<item>` value in both files, none contains any of `"Temps fort"`, `"temps fort"`, `"Creux"`, `"creux"`, `"Highlight"`, `"highlight"`, `"Lowlight"`, `"lowlight"` (assert with the offending key in the message). Comments are not values and are not read.
  - `the stones keep their material words`: en `path_spine_stone_small_lowlight == "Small lava stone"`, `path_spine_stone_large_highlight == "Large gem"`; fr `"Petite pierre de lave"`, `"Grande gemme"`.
- [ ] **Step 2: Run, expect FAIL** (`--tests 'app.pbbls.android.features.path.valence.*'`).
- [ ] **Step 3: Change the values** of the table, update `ValenceCopyTest`'s four expectations (`"Negative"`, `"Positive"`, `"Négatif"`, `"Positif"`) and `ExplorerSheetTest`'s description. `git grep -n -i 'highlight\|lowlight' apps/android/app/src/test` and fix any other test that asserts a rendered old word (a test asserting `Valence.HIGHLIGHT_*` or a server title such as `"First lowlight"` is not a rendered polarity word: leave it).
- [ ] **Step 4: Run** the valence and achievements suites, then the gates.
- [ ] **Step 5: Append the decision-log entry** `## 2026-12-20 — Polarity is named positive, neutral, negative on Android`, format of the 2026-12-19 entry: Status taken; Scope android; Context (iOS renamed on 2026-12-19, the pebble block's polarity cell names them for a reader who never saw the picker); Decision (on Android the polarity reads Positive / Neutral / Negative, « Positif / Neutre / Négatif », in the picker, the fan's word and TalkBack, the help line and the six firsts; resource names, stored values, `ValencePolarity` and `Valence` names unchanged); Why (same as iOS; plain words, no contract change); Consequences (web still says the old words until its own issue; the stones' material names stay); Supersedes none; Refs #1814, the Android spec.
- [ ] **Step 6: Commit** `feat(android): polarity reads positive, neutral, negative`.

---

## Part 2 — The pebble block on a pebble's page (`feat/1814-android-pebble-block`)

### Task 2: What each cell says

**Files:**
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/card/block/logic/PebbleBlockContent.kt`, `PebbleBlockWords.kt`, `BlockFigures.kt`
- Modify: both `strings.xml`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/card/block/logic/PebbleBlockContentTest.kt` (Robolectric; `@Config(qualifiers = "fr")` on the French tests, `"en"` on one)

**Interfaces:**
- Consumes: `MomentPebble`, `EmotionRef`, `DomainRef`, `Valence`, `ValencePolarity`, `ValenceSizeGroup` (`core/model`); `ReferenceStrings.resourceId(type, slug)` (`core/ui`); `stoneKindRes(size, polarity)` (`features/path/spine/SpineStoneDescription.kt`).
- Produces:
  ```kotlin
  enum class PebbleBlockCell { STONE, EMOTION, DOMAINS, POLARITY, INTENSITY }   // reading order
  @Immutable data class PebbleBlockContent(val valence: Valence?, val emotion: EmotionRef?, val domains: List<DomainRef>) {
      val isEmpty: Boolean          // valence == null
      val polarity: ValencePolarity?
      val intensity: ValenceSizeGroup?
      companion object {
          const val MAX_DOMAINS = 3
          val EMPTY: PebbleBlockContent
          fun of(pebble: MomentPebble?): PebbleBlockContent   // null → EMPTY; domains = pebble.domains.take(3)
      }
  }
  object PebbleBlockWords {
      @StringRes fun labelRes(cell: PebbleBlockCell): Int?                 // null for STONE
      @StringRes val STONE_QUESTION: Int                                   // R.string.pebble_block_ask_stone, drawn as authored
      fun value(cell: PebbleBlockCell, content: PebbleBlockContent, resources: Resources, locale: Locale): String?
      fun domainName(ref: DomainRef, resources: Resources, locale: Locale): String
      fun accessibilityLabel(cell: PebbleBlockCell, content: PebbleBlockContent, resources: Resources, locale: Locale): String
  }
  object BlockFigures {
      val POLARITY_STACK: List<ValencePolarity>   // HIGHLIGHT, NEUTRAL, LOWLIGHT (positive on top)
      val INTENSITY_ROW: List<ValenceSizeGroup>   // SMALL, MEDIUM, LARGE
      fun <T> inks(figure: T, chosen: T?): Boolean
  }
  ```
  Port of iOS `PebbleBlockWords.swift`: `value` on an empty content returns the cell's question lowercased with `locale`; filled, `null` for `STONE` and `DOMAINS` (names sit under the seals), the emotion's localized name (`ReferenceStrings.resourceId(EMOTION, slug)` else `emotion.name`) lowercased, `pebble_block_polarity_<key>` / `pebble_block_intensity_<key>` lowercased. `domainName` is the localized domain name lowercased. `accessibilityLabel`: filled stone = `resources.getString(stoneKindRes(size, polarity))`; empty stone = the stone question as authored; filled domains = `"<label>, <names joined by android.icu.text.ListFormatter.getInstance(locale)>"`, or the label alone when the pebble has no domains; otherwise `"<label>, <value>"`.
- Strings (`pebble_block_*`):

| key | en | fr |
|---|---|---|
| `pebble_block_label_emotion` / `_domains` / `_polarity` / `_intensity` | Emotion / Domains / Polarity / Intensity | Émotion / Domaines / Polarité / Intensité |
| `pebble_block_polarity_highlight` / `_neutral` / `_lowlight` | positive / neutral / negative | positif / neutre / négatif |
| `pebble_block_intensity_small` / `_medium` / `_large` | of the day / of the week / of the month | du jour / de la semaine / du mois |
| `pebble_block_ask_emotion` / `_domains` / `_polarity` / `_intensity` | which one? / which ones? / which way? / from when? | laquelle ? / lesquels ? / quel sens ? / de quand ? |
| `pebble_block_ask_stone` | A stone | Une pierre |

- [ ] **Step 1: Write the failing tests** (iOS `PebbleBlockContentTests` verbatim, Kotlin; a private `pebble(polarity = NEUTRAL, size = SMALL, domains = 0)` builder over `MomentPebble(id, intensity, positiveness, Visibility.PRIVATE, EmotionRef("e1", "angry", "Angry"), domains = (0 until n).map { DomainRef("d$it", "domain-$it", "Domain $it") })`; `fr = Locale.FRANCE`, `res = RuntimeEnvironment.getApplication().resources`):
  - `filledWords`: `of(pebble(HIGHLIGHT, MEDIUM))`: polarity `"positif"`, intensity `"de la semaine"`, emotion `"colère"`, stone `null`.
  - `intensityKeepsDayWeekMonth`: SMALL, MEDIUM, LARGE → `["du jour", "de la semaine", "du mois"]`.
  - `emptyAsks`: `PebbleBlockCell.entries.map { value(it, EMPTY, res, fr) } == ["une pierre", "laquelle ?", "lesquels ?", "quel sens ?", "de quand ?"]`.
  - `threeDomainsAtMost`: `of(pebble(domains = 5)).domains.size == 3`.
  - `pebbleWithoutDomainsAsksNothing`: `value(DOMAINS, of(pebble(domains = 0)), …) == null` and `accessibilityLabel(DOMAINS, …) == "Domaines"`.
  - `cellReadsLabelThenValue`: `accessibilityLabel(POLARITY, of(pebble(HIGHLIGHT, SMALL)), …) == "Polarité, positif"`.
  - `figures`: `POLARITY_STACK.first() == HIGHLIGHT`; `POLARITY_STACK.filter { inks(it, NEUTRAL) } == [NEUTRAL]`; no `INTENSITY_ROW` figure inks when `chosen == null`.
  - `nilPebbleIsEmpty`: `of(null) == EMPTY`; `EMPTY.isEmpty`; `EMPTY.polarity == null`; `!of(pebble()).isEmpty`.
  - `emptyStoneReadsAsAuthored`: `accessibilityLabel(STONE, EMPTY, …) == "Une pierre"`; `labelRes(STONE) == null`; `labelRes(POLARITY) != null`.
  - `filledStoneReadsItsKind`: `accessibilityLabel(STONE, of(pebble(HIGHLIGHT, LARGE)), …) == "Grande gemme"`.
  - `domainNamesJoinInTheLocalesList`: two unmapped domains: names `["domain 0", "domain 1"]`, label `"Domaines, domain 0 et domain 1"`; two mapped (`friends`, `work`): `"Domaines, amis et travail"`.
  - `emptyAccessibilityLabelsCarryTheQuestion`: `accessibilityLabel(EMOTION, EMPTY, …) == "Émotion, laquelle ?"`.
  - `englishReadsTheSame` (`qualifiers = "en"`, `Locale.UK`): `accessibilityLabel(INTENSITY, of(pebble(NEUTRAL, LARGE)), …) == "Intensity, of the month"`; empty polarity value `"which way?"`.
- [ ] **Step 2: Run, expect FAIL** (`--tests 'app.pbbls.android.features.path.card.block.*'`).
- [ ] **Step 3: Implement** the three files and the strings.
- [ ] **Step 4: Run, PASS; gates.**
- [ ] **Step 5: Commit** `feat(android): what the pebble block's cells say`.

### Task 3: The pulp, the ink and its contrast

**Files:**
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/objects/PulpPalette.kt`, `features/path/card/block/logic/BlockRGB.kt`, `features/path/card/block/logic/BlockInk.kt`
- Test: `features/path/card/block/logic/BlockInkTest.kt` (plain JVM)

**Interfaces:**
- Consumes: `CassetteLayout.luminance`, `CassetteLayout.contrast` (stack 1; reuse, do not move); `ObjectMaterials.hex`; `EmotionPalette.shadedHex` / `.secondaryHex`.
- Produces:
  ```kotlin
  @Immutable data class PulpPalette(val face: Long, val hollow: Long, val lip: Long, val shade: Long, val groove: Long, val wall: Long, val ink: Long, val muted: Long) {
      fun color(rgb: Long): Color            // ObjectMaterials.hex(rgb)
      companion object { val LIGHT: PulpPalette; val DARK: PulpPalette; fun of(night: Boolean): PulpPalette }
  }
  data class BlockRGB(val red: Float, val green: Float, val blue: Float) {
      constructor(rgb: Long)
      val luminance: Float                    // CassetteLayout.luminance
      fun mixed(toward: BlockRGB, k: Float): BlockRGB
      val color: Color                        // channels rounded to bytes, through ObjectMaterials.hex
      companion object { fun parse(hex: String): BlockRGB? /* "#RRGGBB" or "#RRGGBBAA", hex digits only, alpha dropped */ }
  }
  object BlockInk {
      const val MINIMUM_CONTRAST = 4.5f
      fun grounds(pulp: PulpPalette): List<BlockRGB>               // face, hollow
      fun contrast(ink: BlockRGB, pulp: PulpPalette): Float       // the worst over grounds
      fun emotion(palette: EmotionPalette?, night: Boolean): BlockRGB
  }
  ```
  `emotion` is iOS's algorithm: light starts from `shadedHex`, night from `secondaryHex`; while `contrast < 4.5`, mix 0.08 toward black (light) or white (night), at most 12 steps; a null palette or an unparsable hex returns `BlockRGB(pulp.ink)`. `dark_color` is not used (near-black in the seed).
- [ ] **Step 1: Write the failing tests** (iOS `BlockInkTests` verbatim). A test table `BlockSeed` of the seven categories (`slug`, `secondary`, `shaded`): anger `#C17575FF` / `#632E2EFF`, fear `#AE91CCFF` / `#56426BFF`, joy `#CF8C39FF` / `#714006FF`, peace `#80BF96FF` / `#32573FFF`, pride `#EA91CEFF` / `#763261FF`, sadness `#8C98BDFF` / `#3E4761FF`, shame `#B9B9B9FF` / `#5E5E5EFF`; each a palette built through `EmotionPalette.fromHex(primary "#808080FF", secondary, light "#F0F0F0FF", surface "#8080801A", dark "#101010FF", shaded)`.
  - `everyEmotionReads`: 7 × {day, night}: `contrast(emotion(p, night), PulpPalette.of(night)) >= 4.5`.
  - `joyKeepsItsShade`: `emotion(joy, false) == BlockRGB(0x714006)`.
  - `shameIsDarkened`: `emotion(shame, false) != BlockRGB(0x5E5E5E)`.
  - `angerIsLightenedAtNight`: `emotion(anger, true) != BlockRGB(0xC17575)`.
  - `nilPaletteInksPlain`: `emotion(null, false) == BlockRGB(PulpPalette.LIGHT.ink)`.
  - **Review Focus 3** `malformedHexInksPlain`: `parse("#XYZ") == null`, `parse("#+1234F") == null`; a palette whose `shadedHex` and `secondaryHex` are `"#+1234F"` (build the data class directly if `fromHex` rejects it) inks `PulpPalette.DARK.ink` at night and `LIGHT.ink` by day.
  - `plainAndMutedInkRead`: both schemes: `contrast(BlockRGB(pulp.ink), pulp) >= 4.5` and the same for `muted`.
  - `eightDigitHex`: `parse("#714006FF") == BlockRGB(0x714006)`.
  - `mixingMovesTowardTheOtherColour`: white mixed toward black at 0 is white, at 1 is black, at 0.5 darker.
  - `groundsAreFaceAndHollow`.
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run, PASS; gates (`ThemeLiteralsTest` included: no `Color(0x…)` in `features/`).**
- [ ] **Step 5: Commit** `feat(android): the pulp's palette and the emotion's ink`.

### Task 4: Box metrics and the wax seal

**Files:**
- Create: `features/path/card/block/logic/PebbleBlockLayout.kt`, `features/path/card/block/logic/WaxSealGeometry.kt`, `features/path/card/block/WaxSealImages.kt`, `core/designsystem/objects/WaxPalette.kt`
- Test: `features/path/card/block/logic/PebbleBlockLayoutTest.kt`, `features/path/card/block/WaxSealTest.kt` (Robolectric NATIVE)

**Interfaces:**
- Consumes: `CardLayout.cardWidth(maxWidth)`, `CardLayout.VERSO_STONE_WIDTH` (150 dp; it stays in `CardLayout` after part 4), `StoneGeometry.STONE_WIDTH_DP`, `PebbleOutlineGeometry.aspectRatio(size)`, `UuidHash.fnv1a`, stack 1's SplitMix64 (if it is private to the grain file, add `internal class SplitMix64(seed: Long) { fun next(): Long; fun nextUnit(): Double }` in `features/path/card/block/logic/SplitMix64.kt`, a port of iOS `PostmarkNoise.swift`'s, and do not touch the grain's), `GlyphStroke`, `parseViewBox`, `PathParser`.
- Produces:
  ```kotlin
  object PebbleBlockLayout {
      // every Global Constraints box metric as a Dp / Float constant: GAP, ROW_HEIGHT, BAND_HEIGHT, CELL_PADDING, HOLLOW_RADIUS, BOX_RADIUS,
      // SEAL_HOLLOW, SEAL, CURVE (DpSize 30×19), CURVE_PITCH, FIGURE_BOX (22×22), FIGURE_GAP, LARGE_STONE_SHARE, OVAL_SHARE, OVAL_ASPECT,
      // STONE_IN_OVAL, SHADOW_RADIUS, SHADOW_Y, SHADOW_OPACITY_DAY, SHADOW_OPACITY_NIGHT, LABEL_MAX_FONT_SCALE = 1.35f, FIGURES_UNDER_AT_FONT_SCALE = 1.5f
      fun sizeShare(size: ValenceSizeGroup): Float      // 0.58, 0.72, 1
      fun boxWidth(maxWidth: Dp): Dp                     // CardLayout.cardWidth(maxWidth)
      fun column(boxWidth: Dp): Dp                       // (boxWidth − 3·GAP) / 2
      val STONE_CELL_HEIGHT: Dp                          // 2·ROW_HEIGHT + GAP
      fun oval(column: Dp): DpSize                       // OVAL_SHARE·column wide, OVAL_ASPECT·width tall
      fun versoStoneSize(size: ValenceSizeGroup): DpSize // width VERSO_STONE_WIDTH × STONE_WIDTH_DP[size] / STONE_WIDTH_DP[LARGE]; height width / aspectRatio(size)
      fun stoneSize(size: ValenceSizeGroup, column: Dp): DpSize   // iOS stoneSize: fit versoStoneSize into (LARGE_STONE_SHARE·column × STONE_IN_OVAL·oval.height), × sizeShare
  }
  object WaxSealGeometry {
      const val LOBES = 11; const val INNER = 0.9f; const val LEAN = 0.3
      fun radii(seed: Long, radius: Float): List<Float>
      fun outline(seed: Long, rect: Rect): Path          // iOS outline: leans from SplitMix64(seed xor 0xA5A5_A5A5_A5A5_A5A5), quad curves through midpoints, first spoke at −π/2
  }
  object WaxPalette { val SIENNA: Long = 0xA0522D; val RIM: Long = 0xB8683F; val DEEP: Long = 0x7A3B1E; val SHEEN: Long = 0xF2C8A4; val CAST: Long = 0x2E1608 }
  object WaxSealImages {
      fun image(domainId: String, strokes: List<GlyphStroke>?, viewBox: String?, sidePx: Int): ImageBitmap?   // memoised (synchronized LinkedHashMap, at most 48 kept)
      val renders: Int                                   // for tests
      fun forget()                                       // tests only
  }
  ```
  The seed is `UuidHash.fnv1a(domainId)` (unsigned 32-bit, iOS `StableHash.seed`). The key is `(domainId, strokes, viewBox, sidePx)`: a seal drawn before the reference domains load has no glyph and must not stand in for the one drawn after. The art is iOS `WaxSealArt` (read `Block/WaxSeal.swift` for the cast, body, rim and pressed glyph), drawn once into `ImageBitmap(sidePx, sidePx)` through `CanvasDrawScope`; seals are not dimmed at night (iOS draws one wax). A render that throws is caught with `runCatchingCancellable`, logged once (tag `"pebble-block"`) and remembered as null.
- [ ] **Step 1: Write the failing tests:**
  - `PebbleBlockLayoutTest` (iOS verbatim, Dp values): `column(342.dp) == 160.5.dp`; `STONE_CELL_HEIGHT == 179.dp`; `boxWidth(393.dp) == CardLayout.cardWidth(393.dp)`; `stoneFitsItsOval` (each size × maxWidth 320, 393, 440: `stone.width <= oval.width`, `stone.height <= oval.height + 0.001.dp`); `ovalIsWiderThanTallAndFitsItsCell` (column of 342: width `0.92·column`, height `0.84·width` within 0.001, `width < column`, `height <= STONE_CELL_HEIGHT − 2·CELL_PADDING`); `mockMetrics` (`HOLLOW_RADIUS == 12.dp`, `BOX_RADIUS == 16.dp`, `BAND_HEIGHT == 64.dp`); `sizesKeepTheirOrder` (heights small < medium < large at 393); `largeStoneOnTheMocksBox` (column of 342: `large.width <= 0.8·column`, `large.height == STONE_IN_OVAL·oval.height` within 0.001).
  - `WaxSealTest`: `seededEdge` (`radii(7, 16.5f)` equal to itself, unequal to `radii(8, 16.5f)`, every radius in `[0.9·16.5, 16.5]`, size 11) and the cross-surface pin `radii(7, 16.5f)` == `[15.493219, 14.877701, 16.336255, 15.811835, 15.596529, 15.261562, 15.622122, 15.391327, 15.071526, 15.531683, 15.020874]` within 1e-4 (iOS's SplitMix64, so each domain pours the same seal on both phones); `seedIsTheStableHash` (`UuidHash.fnv1a("33333333-3333-4333-8333-333333333301") == 3295716450L`); `outlineStaysInItsRect` (rect 33 × 33: path non-empty, bounds inside the rect grown by 0.01); `rendersOncePerDomainAndSize` (same domain and size twice → `renders` +1; another domain → +2); **Review Focus 1** `glyphArrivingLaterRendersAfresh` (strokes `[GlyphStroke("M 40,160 L 100,40 L 160,160 Z", 6f)]`, viewBox `"0 0 200 200"`: `image(d, null, null, 99)` then `image(d, strokes, vb, 99)` → +2; again with strokes → still +2).
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run, PASS; gates.**
- [ ] **Step 5: Commit** `feat(android): the pebble block's metrics and its wax seals`.

### Task 5: The block's cells and the collections line

**Files:**
- Create in `features/path/card/block/`: `PebbleBlock.kt` (the box, `BlockCellText`, `Modifier.blockCell`), `PulpRelief.kt` (`PulpShape`, `Modifier.pulpHollow`, `DrawScope.engrave`, the slab), `StoneCell.kt`, `EmotionCell.kt`, `DomainsCell.kt`, `PolarityCell.kt` (+ `PolarityCurves`), `IntensityCell.kt` (+ `IntensityFigures`)
- Create: `features/path/card/CollectionsLine.kt`
- Modify: `core/designsystem/SpineTypography.kt` (three styles), `core/designsystem/SpineTypographyTest.kt` rows if it pins each style
- Create: `app/src/screenshotTest/kotlin/app/pbbls/android/PebbleBlockScreenshots.kt`
- Test: `features/path/card/block/PebbleBlockUiTest.kt` (Robolectric NATIVE, `PebblesTestHarness { PebblesTheme { … } }`)

**Interfaces:**
- Consumes: Tasks 2–4; `LitStone(valence, palette, glyph, seed, press, width = …, rings = 0f)` and `rememberStonePressState()` (`core/ui/render/stone/LitStone.kt`), wrapped LTR; `rememberStoneOutline(MEDIUM, NEUTRAL)`, `StoneGeometry.outlineBox(MEDIUM)`, `DrawScope.drawFlatStone(…)` (`core/ui/marks/CairnMark.kt`); `DolmenMark`'s proportions (upright 20 × 11, spread 13, cap 29 × 10, sink 3); `drawObjectGrain(ObjectGrain.FIBRE, …)`; `PbblsGlyphImage(PbblsGlyph.COLLECTION, …)` and `SpineTypography.cardBandName` (as `CollectionBand` draws a name today); `R.string.card_collections_a11y`.
- Produces:
  ```kotlin
  // SpineTypography
  val blockLabel: TextStyle    // ysabeau(10.sp, 650, 0.18f.em, features = SMALL_CAPS)
  val blockValue: TextStyle    // ysabeau(13.sp, 400, italic = true)
  val blockDomain: TextStyle   // ysabeau(11.sp, 400, italic = true)

  @Composable internal fun PebbleBlock(
      content: PebbleBlockContent,
      pebble: MomentPebble?,
      palette: EmotionPalette?,
      domains: List<Domain>,              // the reference domains, for the seals' glyphs
      width: Dp,
      modifier: Modifier = Modifier,
      stoneFocus: FocusRequester? = null, // part 3 moves TalkBack here when a completion lands
      announce: Boolean = false,          // part 3: the stone cell is a polite live region reading "Your pebble. <stone>"
      onEmptyTap: (() -> Unit)? = null,   // part 3: only an empty block answers a tap
  )
  @Composable internal fun CollectionsLine(collections: List<PebbleCollection>, modifier: Modifier = Modifier)
  internal const val PEBBLE_BLOCK_TAG = "pebble_block"
  ```
  Layout (iOS `PebbleBlock.body`): padding `GAP` round a column of two rows, `GAP` apart. Top row: the stone cell (`column` wide, at least `STONE_CELL_HEIGHT`, as tall as its neighbour column) beside a column of the emotion cell and the domains cell (each at least `ROW_HEIGHT`; the domains cell measured first, `Modifier.weight` on the emotion). Bottom row: polarity and intensity (each `column` wide, at least `BAND_HEIGHT`, equal heights through `IntrinsicSize.Max`). The slab behind: `drawWithCache` building, once per size and `night`, the `BlurMaskFilter` shadow paint, the relief fills (lip top/leading, shade bottom/trailing, face inset 1 dp) and the fibre grain clipped to the slab. Every hollow (`cell`, `oval`, `round`) is three flat fills in `drawWithCache`: shade top/leading, lip bottom/trailing, hollow inset 1 dp; no blur. Blind figures use `engrave` (lip copy +1.6 dp, wall copy, groove copy +0.9 dp).
  Each cell is `Modifier.clearAndSetSemantics { contentDescription = PebbleBlockWords.accessibilityLabel(…) }`, its drawings decorative. `BlockCellText`: the label in `blockLabel`, `pulp.muted`, its font scale capped at `LABEL_MAX_FONT_SCALE` (a `LocalDensity` override on the label alone); the value 3 dp under it in `blockValue`, in `pulp.muted` when the content is empty, otherwise the cell's ink. Cells: **Stone**, the oval hollow centred, holding `LitStone(…, width = stoneSize(...).width, rings = 0f)` in LTR, or on an empty block `stringResource(STONE_QUESTION)` in `blockValue`/`muted`, centred. **Emotion**, the name in the emotion ink. **Domains** (iOS `DomainsCell.swift`): three `SEAL_HOLLOW` round hollows in equal thirds, a `SEAL` seal (`WaxSealImages.image(...)` at `SEAL` in px) in each filled one, the name under each in `blockDomain`, centred, wrapping, never truncated; a pebble with no domains keeps one line of `blockValue` height under the hollows so names landing later never grow it; an empty block asks « lesquels ? » under its label and prints no names' line. **Polarity**, the value in plain ink; `PolarityCurves` (iOS `PolarityCurves.curve`, stroke 1.6 dp round, neutral dot radius 2.2 dp) at the trailing edge, centred on the cell, outside the layout, or under the words at font scale ≥ `FIGURES_UNDER_AT_FONT_SCALE`; the chosen curve in the emotion ink, the others engraved. **Intensity**, same placement; `IntensityFigures` (iOS `IntensityCell.swift`: pebble 16 × 7 via `drawFlatStone`, menhir 8 × 19 as an upright, dolmen in `DolmenMark`'s proportions scaled into `FIGURE_BOX`, `FIGURE_GAP` apart, on a 1 dp pressed ground line). `onEmptyTap != null && content.isEmpty`: the whole box is `clickable` with no role and no click label (the button below is TalkBack's route), and `clearAndSetSemantics` keeps it out of the traversal as an action. Ink: `BlockInk.emotion(palette, night).color`.
  `CollectionsLine` (iOS `CollectionsLine.swift`): each collection is the collection mark (14 dp, `colors.ink`) and its name (`cardBandName`, `colors.ink`), laid from the leading edge, 14 dp apart, 4 dp between lines, no knots; nothing when empty; one TalkBack node `card_collections_a11y` with the names as the locale's list. Android collections carry no glyph, so every mark is `PbblsGlyph.COLLECTION`, as the band draws it today.
- [ ] **Step 1: Add the three styles**; run `SpineTypographyTest`, PASS.
- [ ] **Step 2: Write the failing UI tests** (`PebbleBlockUiTest`, `@Config(qualifiers = "fr")`; fixture: `MomentPebble` positiveness 1, intensity 2, emotion `angry`, domains `friends`, `work`; reference `Domain`s with strokes):
  - `eachCellIsOneNodeInOrder`: the nodes under `PEBBLE_BLOCK_TAG` with a content description are, in traversal order, `["Gemme moyenne", "Émotion, colère", "Domaines, amis et travail", "Polarité, positif", "Intensité, de la semaine"]`.
  - `emptyBlockAsks`: `PebbleBlockContent.EMPTY`: `["Une pierre", "Émotion, laquelle ?", "Domaines, lesquels ?", "Polarité, quel sens ?", "Intensité, de quand ?"]`.
  - `fourDomainsShowThree`: a pebble with four domains draws three names.
  - **Review Focus 1** `domainsWithoutReferenceKeepHeight`: the same pebble composed with `domains = emptyList()` (no reference yet) and with the reference: equal block heights.
  - **Review Focus 2** `largestFontNeverTruncates` (`fontScale = 2f`, width 361 dp, three unmapped domains named « développement personnel », « santé mentale », « vie de famille »): every text node's `TextLayoutResult.hasVisualOverflow == false`; the block is taller than at font scale 1.
  - `emptyBlockTapAsks`: `onEmptyTap` counted once by a click at the block's centre; a filled block with `onEmptyTap` set ignores the click.
  - `emotionNameWearsTheBlockInk`: with the joy palette, the emotion value's `TextLayoutResult.layoutInput.style.color == BlockInk.emotion(joy, night = false).color` and the polarity value's is `PulpPalette.LIGHT.color(PulpPalette.LIGHT.ink)` (one colour, the emotion's own; every other value plain).
  - `CollectionsLineTest` (same file): two collections → one node `"Collections : Été 2026 et Le groupe"`; none → no node.
- [ ] **Step 3: Implement** the cells, the box and `CollectionsLine`.
- [ ] **Step 4: Previews.** `PebbleBlockScreenshots.kt`: `@PreviewTest` for `filled` (angry, two domains), `threeKinds` (one per `HIGHLIGHT_SMALL`, `NEUTRAL_MEDIUM`, `LOWLIGHT_LARGE`, fear palette), `longDomainNames`, `fourDomainsShowThree`, `noReferenceDomains`, each paper and night (`PebblesTheme(darkTheme = …)`), plus `@PreviewLargeFont` and `@PreviewFrench` on `filled`. Render once locally (`./gradlew updateDebugScreenshotTest`) and look at every PNG against the spec's diagram: two equal columns, stone centred in its oval, seals in thirds, curves positive on top, figures on the ground line, nothing truncated. **The dark pulp is a proposal**: send the light and night PNGs of `filled` to the coordinator for the maintainer (iOS's dark pulp was validated on iOS; the values are the same).
- [ ] **Step 5: Weight check.** In the Spine Lab or a debug run, scroll a page with the block: `adb shell dumpsys gfxinfo app.pbbls.android framestats` shows no frame drawn while the page is still (nothing animates at rest).
- [ ] **Step 6: Run, PASS; gates.** **Step 7: Commit** `feat(android): the pebble block's cells and the collections line`.

### Task 6: On a pebble's page

**Files:**
- Create: `features/path/card/logic/PageBlocks.kt`, `features/path/card/MomentPageBlocks.kt`
- Modify: `features/path/PebbleDetailScreen.kt` (the pebble page at rest draws `PebbleCard`, then `PebblePageBlocks`; `MarkPrint`'s `pebbleBlocks` slot becomes `PebblePageBlocks`), `features/path/card/PebbleCard.kt` and `CardRecto.kt` (both of stack 3's `CardLeaf` call sites, the classic's in the shell and the one under any other object, get no words: `CardLeaf(description = null)`; the dateline stays until Task 11), `features/path/PebbleDetailViewModel.kt` (warms the fibre grain)
- Delete: `features/path/card/CardPageVoice.kt` once `MomentPageBlocks` draws the voice and `MarkPrint`'s `pebbleBlocks` slot no longer names it (grep first)
- Modify: `app/src/screenshotTest/kotlin/app/pbbls/android/PebbleDetailScreenshots.kt` (a pebble page with words, voice, two collections and the block), `apps/android/CLAUDE.md` (divergence table: one row)
- Test: `features/path/card/logic/PageBlocksTest.kt` (JVM), `features/path/PebbleDetailPageTest.kt` (Robolectric, drives `PebbleDetailContent`)

**Interfaces:**
- Consumes: Tasks 2–5; `CardLayout.FOOTER_PADDING_H` (16 dp) and `FOOTER_PADDING_V` (12 dp), `colors.cardRule`, `SpineTypography.cardLeafBody`; `ObjectGrainTiles.prewarm`; `@DefaultDispatcher`.
- Produces:
  ```kotlin
  enum class PageBlock { NOTE, VOICE, COLLECTIONS }     // part 4 adds SHARING first
  object PageBlocks { fun shown(words: String?, hasVoice: Boolean, isPebble: Boolean = true, hasCollections: Boolean = false): List<PageBlock> }
  @Composable internal fun MomentPageBlocks(
      detail: MomentDetail,                              // words = detail.description, note = detail.voice, collections = detail.pebble?.collections
      voice: (@Composable (VoiceNote) -> Unit)?,         // stack 3's voice slot type; the row shows when detail.voice and this are non-null
      isPebble: Boolean,
      modifier: Modifier = Modifier,
  )
  /** The pebble page's blocks under its object: MomentPageBlocks, then the PebbleBlock. MarkPrint's pebbleBlocks slot and the page at rest. */
  @Composable internal fun PebblePageBlocks(detail: MomentDetail, palette: EmotionPalette?, domains: List<Domain>, voice: (@Composable (VoiceNote) -> Unit)?, width: Dp, modifier: Modifier = Modifier)
  ```
  `shown`: `NOTE` when `words` has a non-whitespace character, `VOICE` when `hasVoice`, `COLLECTIONS` when `isPebble && hasCollections`. `MomentPageBlocks` draws nothing when `shown` is empty; otherwise the rows at the card's width, a 1 dp `cardRule` between neighbours (never before the first or after the last). Note: the words in `cardLeafBody`, `colors.ink`, start-aligned, `FOOTER_PADDING_H` / `FOOTER_PADDING_V`, never truncated. Voice: the machine, full width, `FOOTER_PADDING_V`. Collections: `CollectionsLine` with the footer paddings. `PebblePageBlocks`: `Column(Modifier.width(width), spacing 24.dp) { MomentPageBlocks(detail, voice, isPebble = true); PebbleBlock(PebbleBlockContent.of(detail.pebble), detail.pebble, palette, domains, width) }`, 40 dp of foot room under the block (the voice's shadow room, as `CardPageVoice` kept). The page passes `width = PebbleBlockLayout.boxWidth(maxWidth)` from the same `BoxWithConstraints` that hands `ObjectSizes.openedWidth(maxWidth)` to the object. It replaces `CardPageVoice` in both places stack 3 draws it: the pebble page at rest, and `MarkPrint`'s `pebbleBlocks` slot. `PebbleDetailViewModel.start` launches `withContext(defaultDispatcher) { ObjectGrainTiles.prewarm(setOf(ObjectGrain.FIBRE)) }` once (inject `@DefaultDispatcher` if the ViewModel has none; fake it with the test dispatcher in `PebbleDetailViewModelTest`'s harness).
- [ ] **Step 1: Failing tests.** `PageBlocksTest`: `pebbleOrder` (`shown("x", true, true, true) == [NOTE, VOICE, COLLECTIONS]`); `blankWordsPrintNoNote` (`shown("  \n", false, true, false) == []`); `bareHasNoCollections` (`shown("x", true, isPebble = false, hasCollections = true) == [NOTE, VOICE]`); `noCollectionsNoLine`. `PebbleDetailPageTest` (`qualifiers = "fr"`): a pebble with words « Le refrain, enfin. », two collections and no voice: the words appear exactly once on the page; the nodes read, top to bottom after the card, the words, `"Collections : …"`, then the five cells; the block exists under `PEBBLE_BLOCK_TAG`.
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement**, and move the leaf's words off the card. The verso, the turn and the band are untouched in this part (the collections show twice, on the band and on the page, until part 4, as on iOS).
- [ ] **Step 4: Divergence row.** In `apps/android/CLAUDE.md`'s table add `| The pebble block (moulded pulp, hollows, wax seals) is hand-drawn in Compose, not stock Material; the controls around it stay stock | #1814 |` (or extend stack 1's hand-drawn-objects row if it already names the block).
- [ ] **Step 5: Run, PASS; gates.** Render `PebbleDetailScreenshots` and look: card, words, collections line, block.
- [ ] **Step 6: Commit** `feat(android): the pebble block on a pebble's page`.

---

## Part 3 — The empty block on a bare moment (`feat/1814-android-empty-block`)

### Task 7: The bare page ends on the empty block; a completion lands on the filled one

**Files:**
- Modify: `features/path/card/BareMomentPage.kt` (`BarePlace` → `BareCall`; the blocks under the object), `features/path/PebbleDetailScreen.kt` (MarkPrint's slots, focus and announce), both `strings.xml`
- Modify: `app/src/screenshotTest/kotlin/app/pbbls/android/PebbleDetailScreenshots.kt`, `PebbleBlockScreenshots.kt` (`empty`, `emptyLargeFont`)
- Test: `features/path/card/BareMomentPageTest.kt` (rewrite its place assertions), `features/path/card/logic/PageBlocksTest.kt`, `features/path/PebbleDetailCompletionTest.kt` (Robolectric, drives `PebbleDetailContent` through a print)

**Interfaces:**
- Consumes: `PebbleBlock(PebbleBlockContent.EMPTY, pebble = null, palette = null, domains = emptyList(), width, onEmptyTap = onComplete)`; `MomentPageBlocks(detail, voice, isPebble = false)`; stack 3's `BareObject`, `BareMomentBlocks`, `BareMomentPage` and `MarkPrint` (names above).
- Produces: stack 3's `BareMomentBlocks` with its body replaced and one required parameter added (`blockWidth`), which `BareMomentPage` and `MarkPrint`'s `bareBlocks` call site compute as `PebbleBlockLayout.boxWidth(maxWidth)` from the `BoxWithConstraints` that sizes the object; nothing else in either signature changes:
  ```kotlin
  /** The bare page's blocks under its object: note, voice, the empty pebble block, the call. MarkPrint's bareBlocks slot. */
  @Composable internal fun BareMomentBlocks(
      detail: MomentDetail, onComplete: () -> Unit, hasDraft: Boolean, onAddWords: (() -> Unit)?,
      voice: (@Composable (VoiceNote) -> Unit)?, zone: ZoneId, blockWidth: Dp, modifier: Modifier = Modifier,
  )
  ```
  Body: `MomentPageBlocks(detail, voice, isPebble = false)`, then the empty `PebbleBlock`, then `BareCall`, 24 dp apart. `MarkPrint` already makes the bare blocks untouchable mid-print; nothing to add. `BareCall` (private, iOS `BareCall`): with a draft only, the kicker `bare_place_started` (« Tu avais commencé ») as a heading, 14 dp above; the primary button `record_action_continue` with a draft, else `complete_cta`; under it `richer_add_words` while there are no words, a 48 dp target. "Not a pebble yet", its sentence, the dashed place, the album corners and the ghost stone go. The empty box's tap calls the same `onComplete`.
  Completion (iOS `HeldCardPage` `.task(id: announcing)`): when the print lands, the bare blocks have faded out and the pebble's blocks in (stack 3's `MarkPrint` crossfade: no per-cell animation; under reduced motion a crossfade only). This replaces stack 3's landing announce: the object node stops being a live region. Instead, at `print.done` the page calls `stoneFocus.requestFocus()` on the block's stone cell (which is `focusable()` only while `announce` is true) and holds `announce = true` for `ANNOUNCE_HOLD_MS` (1 000 ms, the constant the page already has), during which the stone cell is a `LiveRegionMode.Polite` node reading `"<pebble_block_heading>. <stone kind>"`. `PebblePageBlocks` gains `stoneFocus: FocusRequester? = null, announce: Boolean = false` and hands them to `PebbleBlock`.
- Strings: add `pebble_block_heading` = Your pebble / « Ton galet ». Delete `bare_place_kicker` and `bare_place_body` (stack 3 rewrote the latter's value; both lose their last reader here). `card_verso_heading` stays until part 4 (the verso still reads it).
- [ ] **Step 1: Failing tests.** `PageBlocksTest`: `bareWithWords` (`shown("x", true, isPebble = false) == [NOTE, VOICE]`), `bareWithoutWords` (`shown(null, false, isPebble = false) == []`). `BareMomentPageTest` (`fr`): a bare moment with no words: no node reads « Pas encore un galet »; the five empty cells read their questions; the button reads « En faire un galet » and « Ajoute quelques mots » is under it; with a draft, « Tu avais commencé » (a heading) then « Continuer »; a click on the empty box calls `onComplete` once; a bare moment with words prints them once and offers no "Add a few words". `PebbleDetailCompletionTest`: drive the state from bare to `completing` with a pebble and let the print finish (`mainClock.advanceTimeBy` past the print): no node reads a question any more, the stone cell is focused and its description starts with « Ton galet. »; after 1 000 ms more it no longer does.
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** `MarkPrint`'s slots already hold `BareMomentBlocks` and (Task 6) `PebblePageBlocks`: only the announce moves. Stack 3's `the bare page opens on its object` test changes its tail to the questions and « En faire un galet »; its `the sentence speaks of a pebble` test is deleted with the sentence.
- [ ] **Step 4: Renders:** the bare page (no words; words + voice; a draft), the print at t = 0.6 (mid-crossfade, the box's top fixed) and t = 1 (filled, the emotion inked). Look at each.
- [ ] **Step 5: Run, PASS; gates.** **Step 6: Commit** `feat(android): the empty pebble block on a bare moment`.

---

## Part 4 — No verso, no turn, no face (`feat/1814-android-no-turn`)

### Task 8: The face leaves the key, the Path and the flight

**Files:**
- Modify: `navigation/PebblesKeys.kt` (`PebbleDetail`), `navigation/Navigator.kt` (`navigateToDetail`, `closeMomentDetail` KDoc), `navigation/PebblesEntryProvider.kt`, `features/path/PathScreen.kt`, `features/path/spine/SpineWeek.kt` (both branches: the rail's and stack 3's open branch, which calls `onOpen(moment, CardFace.RECTO)`), `features/path/spine/SpinePebble.kt` (the stone; `SpineSlot` and `SpineObjectRow` already take `onOpen: (PathMoment) -> Unit` and need no change), `features/path/card/logic/CardFlight.kt` (`heldCardFlies`, `placeholderFor`; stack 3's `spineCardFlies(drawsObject)` stays), `features/path/PebbleDetailScreen.kt` (`requestedFace`, `faceRequest`, the face-driven `face` and its effects; `MarkPrint`'s `sealed` drops `requestedFace = RECTO`; stack 3 already removed `printedOver`/`printedRequest`), every `app/src/debug` caller (`SpineLabWeek`, `SpineLabActivity`)
- Delete: `core/model/CardFace.kt`; `StoneMotion.OPEN_DELAY_MS` if nothing else reads it
- Test: modify `navigation/PebblesKeysTest.kt`, `NavigatorTest.kt`, `NavigatorCloseMomentDetailTest.kt`, `PebbleDetailContentKeyTest.kt`, `features/path/card/logic/CardFlightTest.kt`, `features/path/spine/SpineWeekTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  @Serializable data class PebbleDetail(@SerialName("pebbleId") val momentId: String) : PebblesKey, BarKey
  fun navigateToDetail(key: PebblesKey)   // a PebbleDetail of the moment already on top is left as it is (nothing to re-ask)
  // PathScreen: onOpenDetail: (String) -> Unit; onPebbleTap: (PathMoment) -> Unit
  // SpineWeek / SpinePebble: onOpen: (PathMoment) -> Unit
  // CardFlight: heldCardFlies(printing: Boolean, leaving: Boolean); placeholderFor(momentId: String): String; spineCardFlies(drawsObject: Boolean) unchanged (stack 3)
  // PebbleDetailScreen(momentId, modifier, onEditMoment, onEditPebble, onMomentDeleted, onCompleteRequested, showBack, onBack, viewModel) — no face, no request
  ```
  `SpinePebble`'s stone press does exactly what the card press does: plays the press and opens at once; `openJob` and the delay go (iOS: a stone press opens like any press). `PebbleCard` (stack 3's, with `markLanding`) keeps its turn until Task 9 but no longer takes `requestedFace`/`faceRequest`: its turn state starts on the recto and its request effect goes. `CardTurn.kt` keeps a file-private `enum class Side { RECTO, VERSO }` for that one task if it needs one; Task 9 deletes the file.
- [ ] **Step 1: Failing tests.**
  - `PebblesKeysTest`: replace the two face tests with **Review Focus 4** `aDetailKeySavedWithAFaceStillRestores`: build a `SavedState` the way the old key saved itself (`savedState { putString("pebbleId", "m1"); putString("face", "VERSO"); putInt("request", 3) }`, under the polymorphic shape `NavKeySerializer<PebblesKey>` writes — encode an old-shaped test-only `@Serializable @SerialName("app.pbbls.android.navigation.PebblesKey.PebbleDetail") data class LegacyDetail(@SerialName("pebbleId") val momentId: String, val face: String, val request: Int) : PebblesKey` through `encodeToSavedState(NavKeySerializer<PebblesKey>(), …)` if building the bundle by hand is impractical) and decode it with `decodeFromSavedState(NavKeySerializer<PebblesKey>(), saved)` → `PebbleDetail("m1")`. Keep `a back stack saved before the split still decodes`. Also through `Json { ignoreUnknownKeys = true }`: `{"type":"…PebbleDetail","pebbleId":"m1","face":"VERSO","request":2}` → `PebbleDetail("m1")`.
  - `NavigatorTest`: `the open moment pressed again keeps its entry` (stack `[Path, PebbleDetail("m1")]`, `navigateToDetail(PebbleDetail("m1"))` → stack unchanged, same size); another moment replaces it as before.
  - `CardFlightTest`: `the held card flies unless printing or leaving`; `the loading page holds a blank card for every open` (`placeholderFor("m1") == "m1"`).
  - `SpineWeekTest`: on the rail, a stone press on a pebble calls `onOpen(moment)` at once (no clock advance needed), as a `SpineSlot` press does. Stack 3's `OpenSpineWeekTest` keeps passing with `onOpen(moment)`.
- [ ] **Step 2: Run, expect a compile failure.** **Step 3: Implement** across the files above. If the savedstate decode of a legacy bundle fails, keep the old fields as ignored, defaulted constructor parameters (`@Suppress("unused") private val face: String? = null, @Suppress("unused") private val request: Int = 0`) with a KDoc line saying why, and keep the test.
- [ ] **Step 4: Run** the navigation, Path, spine and card suites, PASS; gates.
- [ ] **Step 5: Commit** `feat(android): a stone press opens the page as a card press does`.

### Task 9: The verso and the turn go; the sharing row comes

**Files:**
- Modify: `features/path/card/PebbleCard.kt` (both of stack 3's branches lose the turn: the classic keeps `SpineCardShell` + `CardRecto` + `CardLeaf`, any other model keeps its object + `CardLeaf`; gone are `TurnFooter`, the verso's own `SpineCardShell`, `FaceArea`, `VersoSlots`, `turnLayer`, `turnDrag`, `FaceSlot` and the band; `markLanding` stays), `features/path/card/CardLayout.kt` (drop members whose only readers were deleted: `TURN_TARGET`, `MINIATURE_*`, `POSTMARK_*` if `PebblePostmark` does not read them, `BAND_*`, `VERSO_MAT_*`, `bandFoot`, `NOISE_SIZE_PX` — grep each; keep `VERSO_STONE_WIDTH`, `FOOTER_PADDING_*`), `features/path/card/logic/PageBlocks.kt` (`SHARING`), `features/path/card/MomentPageBlocks.kt` (the sharing row), `features/path/PebbleDetailScreen.kt` (the verso announce state goes; Task 7's announce stays), both `strings.xml`, `app/src/screenshotTest/…/PebbleCardScreenshots.kt` (recto only), `apps/android/CLAUDE.md` ("Path rendering": the held-card bullet)
- Delete (each after `git grep` shows no caller left in `src/main`, `src/debug`, `src/screenshotTest`): `card/CardVerso.kt`, `card/CardTurn.kt`, `card/logic/TurnSettle.kt`, `card/FaceMiniature.kt`, `card/CardFooter.kt` (`CardFaceTarget` with it), `card/CollectionBand.kt`, `card/logic/ValenceLockup.kt`, `card/DomainPostmark.kt` (only if neither stack 1's `PebblePostmark` nor any model imports it; `RingFits` and `PostmarkNoise` stay, `PebblePostmark` reads them), (stack 3 deleted `CardCompletion*`). Their tests: `PebbleCardTurnTest`, `CardFooterTest`, `TurnSettleTest`, `ValenceLockupTest`, `DomainPostmarkPixelTest` (with `DomainPostmark`), stack 3's `PebbleCardObjectTest.a tag pebble turns to its verso`, and stack 3's `PebbleDetailPrintTest.the print lands recto up` assertion on `card_verso_heading` (keep its `Role.Image` half).
- Strings to delete with their last reader: `card_turn`, `card_turn_to_pebble`, `card_turn_to_moment`, `card_turn_action_to_pebble`, `card_turn_action_to_moment`, `card_verso_heading`, `card_verso_heading_a11y`, `card_domains_a11y`, and any `valence_span_*` only if `ValenceFan`/`ValenceWord` no longer read it (they do today: keep).
- Test: `features/path/card/logic/PageBlocksTest.kt`, `features/path/card/MomentPageBlocksTest.kt` (Robolectric), `features/path/PebbleDetailPageTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class PageBlock { SHARING, NOTE, VOICE, COLLECTIONS }
  // PageBlocks.shown: SHARING first for a pebble, never for a bare moment
  @Composable internal fun MomentPageBlocks(detail: MomentDetail, voice: (@Composable (VoiceNote) -> Unit)?, isPebble: Boolean, modifier: Modifier = Modifier)   // unchanged; the sharing row reads detail.pebble?.visibility when isPebble
  @Composable internal fun PebbleCard(detail: MomentDetail, palette: EmotionPalette?, ratio: Float?, photoUrl: String?, thumbUrl: String?, soulsById: Map<String, SoulWithGlyph>, modifier: Modifier = Modifier, zone: ZoneId = ZoneId.systemDefault(), leaving: Boolean = false, markLanding: Float = 1f)   // no face, no domains, no turn
  ```
  The sharing row (iOS `MomentPageBlocks.sharing`): `Visibility.iconRes` at 16 dp, 8 dp, `stringResource(visibility.labelRes)` in `SpineTypography.cardFooterGrade`, `colors.ink`, start-aligned, footer paddings, no sentence; one node whose description is `stringResource(R.string.visibility_badge_a11y, grade) + ". " + explanation` (the explanation map moves here from `CardFooter`: SECRET → `record_privacy_secret_explanation`, PRIVATE → `record_privacy_private_explanation`, PUBLIC → `record_privacy_public_explanation`). A bare moment (`isPebble = false`, no `detail.pebble`) gets no sharing row.
- [ ] **Step 1: Failing tests.** `PageBlocksTest` (replacing the part-2 expectations, iOS verbatim): `pebbleOrder` `[SHARING, NOTE, VOICE, COLLECTIONS]`; `pebbleMinimum` (`shown("  \n", false, true, false) == [SHARING]`); `bareNothing` (`== []`); `bareHasNoSharingRow`. `MomentPageBlocksTest` (`en`): a private pebble: a node `"<badge a11y for Private>. <private explanation>"` exists and the explanation is not displayed as text; a bare detail with `isPebble = false` prints no such node. `PebbleDetailPageTest`: no node reads « Retourner » or « Ton galet » at rest; a horizontal swipe on the card changes nothing (the card's bounds and the page's nodes are equal before and after).
- [ ] **Step 2: Make the cuts**, compiling after each file group. Then `git grep -n 'CardVerso\|CardTurn\|TurnSettle\|FaceMiniature\|CardFooter\|CardFaceTarget\|CollectionBand\|ValenceLockup\|CardFace\b\|card_verso_heading\|card_turn' apps/android/app/src` returns nothing but comments, which you then fix.
- [ ] **Step 3: CLAUDE.md.** Rewrite the "The pebble detail is the held card" bullet in "Path rendering" to what is now true: the detail shows the object, unturnable, then the page's rows and the pebble block; the open is shared bounds (`core/ui/SharedCard.kt`) as before; the print is stack 3's `MarkPrint` (recto up, then the blocks crossfade). Keep the HWUI facts and the `LocalSharedTransitionScope` sentence. No other edit.
- [ ] **Step 4: Run the whole unit suite, PASS; gates (Lint: no `UnusedResources`).** Render `PebbleCardScreenshots` and `PebbleDetailScreenshots`: the card at rest is unchanged; the footer and the turn have gone; the sharing row sits under the card.
- [ ] **Step 5: Emulator:** a stone press on the rail opens and flies like a card press; a horizontal drag on the card turns nothing; system back closes the page; rotating mid-print lands at rest.
- [ ] **Step 6: Commit** `feat(android): the opened card no longer turns`.

---

## Part 5 — The header, the page order and sharing (`feat/1814-android-page-header`)

### Task 10: The header's date and the menu with Share

**Files:**
- Create: `features/path/card/logic/CardHeaderDate.kt`, `features/path/DetailMenu.kt`
- Test: `features/path/card/logic/CardHeaderDateTest.kt` (Robolectric, for ICU data), `features/path/DetailMenuTest.kt` (JVM)

**Interfaces:**
- Produces:
  ```kotlin
  object CardHeaderDate {
      /** "Sam. 12 déc. 2026 · 20:30": skeleton EEEdMMMy, " · ", the time with a two-digit hour (skeleton "jjmm"), first letter capitalised in [locale]. */
      fun header(at: OffsetDateTime, zone: ZoneId, locale: Locale): String
      /** What TalkBack reads: DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT, locale) in [zone]. */
      fun spoken(at: OffsetDateTime, zone: ZoneId, locale: Locale): String
  }
  enum class DetailMenuItem { SHARE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE }
  object DetailMenu { fun items(hasPebble: Boolean, canShare: Boolean): List<DetailMenuItem> }
  ```
  `items`: `SHARE` first when `canShare` (a public pebble), then `EDIT_MOMENT`, then for a pebble `EDIT_PEBBLE`, `CHANGE_CARD`, then `DELETE`. `CHANGE_CARD` is stack 2's item (`path_objects_change_card`, `onChangeCard`); `DetailMenu` becomes the one source of the order its `DetailTopBar` hard-codes today.
- [ ] **Step 1: Failing tests.**
  - `CardHeaderDateTest` (zone `Europe/Paris`; `saturday = OffsetDateTime.parse("2026-12-12T19:30:00Z")`; `dawn = "2026-11-12T03:30:00Z"`), iOS `CardDatelineTests` verbatim under the Global Constraints ICU rule: `headerFrench` `"Sam. 12 déc. 2026 · 20:30"` (`Locale.FRANCE`); `headerEnglish` `"Sat, 12 Dec 2026 · 20:30"` (`Locale.UK`); `headerTwoDigitHour` fr `"Jeu. 12 nov. 2026 · 04:30"`, en_GB `"Thu, 12 Nov 2026 · 04:30"`; `headerZone` (`America/New_York`, fr) `"Sam. 12 déc. 2026 · 14:30"`; `spokenFrench` `"samedi 12 décembre 2026 à 20:30"`; `spokenEnglish` `"Saturday, 12 December 2026 at 20:30"`; `regionlessLocales` (`Locale("fr")`, `Locale("en")`): non-blank, no exception.
  - `DetailMenuTest` (iOS `HeldCardMenuTests`): `pebble` `[EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE]`; `bare` `[EDIT_MOMENT, DELETE]`; `publicPebbleSharesFirst` `[SHARE, EDIT_MOMENT, EDIT_PEBBLE, CHANGE_CARD, DELETE]`; `privatePebbleHasNoShare`.
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run, PASS; gates.**
- [ ] **Step 5: Commit** `feat(android): the header's date and a share item in the menu`.

### Task 11: The top app bar carries the date; the leaf leaves; the final page

**Files:**
- Modify: `features/path/PebbleDetailScreen.kt` (`DetailTopBar` → `CenterAlignedTopAppBar` with the date; the menu from `DetailMenu`; the share action stops the voice first), `features/path/card/PebbleCard.kt` (the leaf goes from both of stack 3's branches; the classic draws through `ClassicObject`), `features/path/spine/SpineCard.kt` (`SpineCardFace` keeps stack 3's `markLanding`), `features/path/card/BareMomentPage.kt` (`BareObject` and `BareMomentBlocks` print no date: check stack 3 left none), both `strings.xml`, `docs/decisions/log.md`, `apps/android/CLAUDE.md` (divergence row), `app/src/screenshotTest/…/PebbleDetailScreenshots.kt`
- Delete: `features/path/card/CardLeaf.kt`, `features/path/card/CardRecto.kt`, and `cardDateline` / `bareKicker` when nothing reads them; `card_dateline_emotion_a11y` with its last reader; update stack 3's `PebbleCardObjectTest` (`a classic pebble keeps its card` asserts the words outside the shell now, on the page's note row; `a tag pebble draws its object with the words under it` asserts the words once, in the note row)
- Test: `features/path/PebbleDetailHeaderTest.kt` (Robolectric), `features/path/PebbleDetailPageTest.kt`, stack 2's `features/path/PebbleDetailMenuTest.kt` (its two tests keep passing; add the public-pebble case: « Partager » above « Modifier le moment »)

**Interfaces:**
- Consumes: Task 10; `R.drawable.ic_arrow_back`, `ic_more_vert`, `ic_share`; `SharedPebbleLink.url(pebbleId)`; stack 2's `onChangeCard`.
- Produces: `DetailTopBar(date: String?, spokenDate: String?, showBack: Boolean, onBack: () -> Unit, menuEnabled: Boolean, items: List<DetailMenuItem>, onItem: (DetailMenuItem) -> Unit, initialMenuOpen: Boolean)` (private); `PebbleDetailContent` keeps stack 2's `onChangeCard` parameter and routes `CHANGE_CARD` to it. Stock `CenterAlignedTopAppBar`, transparent container, back as the navigation icon (only when `showBack`), ⋯ as the one action (`DropdownMenu`, a divider before `DELETE`, Delete in `colorScheme.error`, the share item with `ic_share`). Title: the date in `SpineTypography.entryTime`, `colors.ink`, centred, at most two lines, `semantics { contentDescription = spokenDate; heading() }`; nil on Loading and Error (no title). TalkBack order: back, date, ⋯. `PebbleDetailContent` loses `onShare` and gains `onMenuItem`; Share builds the `ACTION_SEND` chooser as today (public pebbles only) after `viewModel.stopVoice()`.
  The object on top is unturnable and carries no leaf. Stack 3's Task 4 already draws every non-classic model as its object; this task makes the classic the same: `val snapshot = MomentObjectSnapshot.from(detail, ratio)`, `spec = MomentObjects.resolve(detail.pebble?.skin, { snapshot })`, and every model draws `MomentObjectDrawings.of(spec)!!.Draw(snapshot, width, MomentObjectContext(palette, soulsById, form = MomentObjectForm.OPENED, markLanding = markLanding), …)` — inside `SpineCardShell` (carrying `sharedCardBounds(detail.id, enabled = flies)`) at stack 3's classic width when `spec.wearsCardShell`, else at `ObjectSizes.openedWidth(maxWidth)` with the bounds on the object node, as stack 3's `SpineSlot` splits it. `ClassicObject` hands `context.markLanding` to `SpineCardFace` (stack 3), so `MarkPrint`'s `sealed` lambda is unchanged. `CardRecto` goes with the leaf.
- [ ] **Step 1: Failing tests.** `PebbleDetailHeaderTest` (`fr`, zone Paris, a public pebble on Saturday 12 Dec 2026 20:30): a node with text `"Sam. 12 déc. 2026 · 20:30"` whose description is `"samedi 12 décembre 2026 à 20:30"` and which is a heading; no `ic_share` icon button in the bar; opening ⋯ shows « Partager » first and « Supprimer » last; a private pebble's menu has no « Partager »; Loading shows no title. **Review Focus 5** `headerAtLargestFontWrapsBetweenTheButtons` (`fontScale = 2f`, width 360 dp, `Wednesday 30 Sept 2026 20:30` fr → « Mer. 30 sept. 2026 · 20:30 »): the title's bounds do not intersect the back or ⋯ buttons' bounds, the title has `lineCount <= 2` and no visual overflow, both buttons are at least 48 dp. `PebbleDetailPageTest`: the page reads, in traversal order, back, the date, ⋯, the object, the sharing row, the words, the voice, the collections, then the five cells; the date is printed nowhere on the page body.
- [ ] **Step 2: Run, expect FAIL.** **Step 3: Implement.** **Step 4: Run the whole unit suite, PASS; gates.**
- [ ] **Step 5: The decision and the divergence.** Append to `docs/decisions/log.md`: `## 2026-12-20 — Android's opened page carries its date in a Material 3 top app bar (#1814)`: Status taken; Scope android; Context (iOS moved the date between two Liquid Glass buttons, #1810); Decision (a stock `CenterAlignedTopAppBar`, the date as its title, back and ⋯ as icon buttons, Share inside ⋯ as on iOS; the page under it is iOS's order and block); Why (platform-native chrome; Liquid Glass has no Android equivalent); Consequences (the header looks different across phones by design; the order, the words and the block do not); Supersedes none; Refs the Android spec, #1814. In `apps/android/CLAUDE.md`'s table add `| The opened page's header is a Material 3 top app bar with the date as its title; iOS draws two Liquid Glass buttons | #1814 |`.
- [ ] **Step 6: Renders:** `PebbleDetailScreenshots` with the bar on a full pebble page and on a bare page, `@PreviewLargeFont` on the French Wednesday date, RTL (back trails). Look: two centred lines, buttons untouched.
- [ ] **Step 7: Commit** `feat(android): the date in the header, the page in its final order`.

---

### Task 12: Stack end — proof, map, submission

**Files:** none beyond what earlier tasks touched.

- [ ] **Step 1: Emulator pass** (the `oxymore-eclipse` Pixel 7 AVD; debug build with `secrets.properties` copied in; signed in to a throwaway account the maintainer provides, never the maintainer's real one), light and night, side by side with the boards the iOS spec names — hub « Le bloc galet » board `boite2/` (the box), `bande2/` and `bande3/` (the bottom band at 2×); the hub is private to the maintainer, so ask the coordinator for exports if it cannot be opened:
  - open a photo pebble from the Path by its object, then by its stone on the rail layout: both fly, and the page reads header, object, sharing, note, voice, collections, block;
  - share a public pebble from ⋯ (the chooser opens; the voice stops);
  - open a bare moment, tap the empty box (the Complete flow opens), complete it, watch the mark land and the box crossfade; TalkBack lands on the stone cell and says « Ton galet »;
  - open a moment from a soul's list and from a collection;
  - TalkBack order: back, date, ⋯, object, sharing, note, voice, collections, stone, emotion, domains, polarity, intensity, each cell one stop reading "label, value";
  - animator duration scale 0 and font scale 2 (Settings → Display), then repeat;
  - weight: `adb shell dumpsys gfxinfo app.pbbls.android reset`, sit on a page with three seals for 5 s, `dumpsys gfxinfo` again: 0 frames rendered while still; open ten pebbles with seals and check the heap with `dumpsys meminfo` stays flat within a few MB.
  Write what differs from the boards in the top PR body; fix only what this stack owns.
- [ ] **Step 2: Device pass (maintainer)** on the Pixel 8 against the iPhone 15 running the iOS build, French, large font, dark (memory: a device pass means against the mock). The maintainer validates the dark pulp here if not already done on Task 5's render.
- [ ] **Step 3: Arkaik.** Through `arkaik-mcp` only (`ARKAIK_TOKEN` exported; if the tools are not available, say so and stop this step): move the Android held-card / moment-detail view's acceptances to `development` (`update_node`) and update the view's description (no verso; the page's rows and the pebble block; the date in the top app bar). Never `live`. Never edit `docs/arkaik/bundle.json`.
- [ ] **Step 4: Submit** with the `gh-stack` skill when the coordinator says so: five draft PRs bottom to top, titles from the parts table, bodies with key files, `Data safety: no change`, the ICU differences recorded (Task 10), `Part of #1814` on parts 1–4 and `Resolves #1814` on part 5, labels `feat` + `android` + `ui`, milestone M64 · New Path. No Kritik finding id, no `## Lab Note`. Never merge.
- [ ] **Step 5: Build journal** (after submission, once for the stack): `node scripts/journal/drop-pebble.mjs --size medium --valence highlight --collection Android --emotion <an honest slug> --title "The pebble block replaces the verso on Android" --image <the filled block's render>`, with a 1–3 sentence first-person entry in plain words.

---

## Self-review notes (for the executor's reviewer)

- Spec coverage, Stack 4: polarity words everywhere, values only (Task 1); the page order (Tasks 6, 9, 11); header with the date, back and ⋯, Share in ⋯ (Tasks 10, 11); object unturnable (Tasks 8, 9, 11); sharing row glyph + grade, TalkBack label + explanation, none on bare (Task 9); note and voice (Task 6); collections as one flat line (Tasks 5, 6); the block exactly as iOS's (Tasks 2–5); bare moment empty box, questions, Make it a pebble with D14 kept, the whole box tappable, "Not a pebble yet" gone (Task 7); MarkPrint then crossfade, focus to the block announcing "Your pebble" (Task 7); verso, turn, `FaceMiniature`, `CardFooter`, face plumbing, `CollectionBand`, `ValenceLockup` out after a grep (Tasks 8, 9); a stone press opens like any press (Task 8); decision log and divergence rows (Tasks 1, 6, 11); renders paper/night/en/fr/large font (Tasks 5, 6, 7, 11).
- iOS tests deliberately not ported: `CardShareSheetTests` (Android shares through an `ACTION_SEND` chooser, no controller to complete); `seededBlockKeepsItsHeight` (Android opens on a placeholder, not a seed; Review Focus 1 is its Android form); `HeldCardSnapshotTests.legacyFaceIsIgnored` (Android saves the face in the navigation key, not a snapshot; Review Focus 4 is its Android form); `SpineTypeTests` rows (Android pins type in `SpineTypographyTest` only where that test already lists styles).
