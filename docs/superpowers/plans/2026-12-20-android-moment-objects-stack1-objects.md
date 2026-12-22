# Android moment objects, stack 1 (Objects) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Android reads `pebbles.skin` and `path_moments.excerpt`, resolves a moment's card model with iOS's exact rules, and draws the six models (`classic`, `instant`, `old-print`, `tag`, `telegram`, `cassette`) in Compose, visible only in a debug-only Object Lab. Nothing visible changes on the Path or the opened page; Android sends no `skin`.

**Architecture:** Pure Kotlin first (decode, the excerpt cut, the model specs, `resolve`, the proposal, the snapshot), tested as tables with iOS's cases verbatim. Then a drawing contract (`MomentObject`: aspect + one composable drawing a snapshot at a width, the same at Path and opened size), `classic` moved onto it by wrapping today's `SpineCardFace`, and the lab. Then the shared forms (materials, grain tiles, type, words, dates, people, speech, photo, shadows, the pebble's ink stamp, postmark and laid stone), then one part per model, each a port value for value of the iOS model of the same name, hand-drawn in `DrawScope`, cached, one hardware layer per object, nothing animating at rest.

**Tech Stack:** Kotlin, Jetpack Compose (BOM material3 1.5), kotlinx.serialization, `android.icu` date skeletons, Coil 3, JUnit 4 + Robolectric (`@GraphicsMode(NATIVE)`), Compose Preview Screenshot Testing (renders on demand), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-20-android-moment-objects-design.md` (section "Stack 1 — Objects"), bound by `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` (as amended 2026-12-17) and the decision log entries 2026-12-16 and 2026-12-17 ("A moment with no stored card model draws its proposal"). The stack-2 ledger rulings in `docs/superpowers/plans/2026-12-16-moment-objects-handover.md` ("From the stack 2 ledger") bind Android too. iOS reference code: `apps/ios/Pebbles/Features/Path/Objects/` on `main` at `d7878e3e7`; iOS tests: `apps/ios/PebblesTests/Objects/`, `apps/ios/PebblesTests/Moments/PebbleSkinWireTests.swift`, `apps/ios/PebblesTests/Fixtures/PebbleSkinFixtures.swift`.

## Parts of this stack (bottom to top)

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1744-android-objects-wire` | `feat(android): read the card model and the excerpt, and resolve a moment's model as ios does` | 1, 2, 3 |
| 2 | `feat/1744-android-objects-contract` | `feat(android): the moment object contract, classic on it, and the object lab` | 4, 5, 6 |
| 3 | `feat/1744-android-objects-forms` | `feat(android): the shared forms of moment objects` | 7, 8, 9 |
| 4 | `feat/1744-android-objects-instant` | `feat(android): the instant print model` | 10 |
| 5 | `feat/1744-android-objects-old-print` | `feat(android): the old print model` | 11 |
| 6 | `feat/1744-android-objects-tag` | `feat(android): the tag model` | 12, 13 |
| 7 | `feat/1744-android-objects-telegram` | `feat(android): the telegram model` | 14, 15 |
| 8 | `feat/1744-android-objects-cassette` | `feat(android): the cassette model` | 16, 17 |
| — | (on part 8) | | 18 (stack end) |

Why this split (the suggested one, kept): part 1 is the cross-surface contract and must be reviewable on its own with no drawing in it; part 2 proves the contract on today's card before any new look exists; part 3 holds every piece two or more models share (the ledger rule "shared forms, never copied"); each model is one reviewable picture. Tag, telegram and cassette get two tasks each because each has a pure geometry or text layer (iOS `TagAssembly`/`TagString`, `TelegramStrips`, `CassetteLayout`/`CassetteShell`) that carries its own table tests and can be rejected apart from the drawing.

Issue #1744, milestone M64 · New Path. Part 1 branches from the base the coordinator names (normally an up-to-date `main`); each later part branches from the tip of the part below. Every branch carries `-android` (Vercel deploy quota).

## Global Constraints

From the specs, verbatim where quoted:

- **Parity is the anti-goal that matters most:** "A pebble resolved `instant` on iOS and `tag` on Android is a regression." The proposal, the resolve rules and the excerpt cut must give iOS's answer on every input. Their tests port iOS's cases verbatim; never edit an iOS expectation to make Android pass.
- Resolve (spec 2026-12-14 amended 2026-12-17): "a stored known slug whose needs are met draws itself (`classic` included); null, unknown, or needs not met draws the proposal for current content, never saved; a moment with no pebble draws its proposal without the pebble's mark. On read paths domains are unknown, so a photo reads `instant`."
- Slugs come from the registry, never literals (decision log 2026-12-16). In `src/main`, the six slug strings appear once each, in `MomentObjects`.
- Excerpt: "six ASCII whitespace characters only, counted in code points, cut on a word, 160." Kotlin `String.length` counts UTF-16 units: never use it for the cut.
- Readers are tolerant: an absent key, `null`, or an unknown string for `skin`/`excerpt` never fails a decode. Android never sends `skin` in this stack.
- Models: "A model that holds state or logic" is an anti-goal: a model draws a snapshot. The only state a model may hold is the photo it fetched itself (`ObjectPhoto`). No `ViewModel`, no service call, no coroutine in a model.
- "An object whose Path form and opened form are two drawings, or which grows a part at opening" is an anti-goal: one composable per model, every measure a multiple of `u = width / 100` (classic keeps its own `u`, Task 5). No branch on Path vs opened except where iOS has one (`classic`, and `context.form` only where the iOS model reads it).
- The moment is a small assembly; the pebble keeps four signs (shape, colour, glyph, dark or luminous side) in every form; no ripples, a real stone is never pinned or clipped; fasteners really fasten; dates in mono; handwriting only in Caveat; people by glyphs with names; nothing appears on the object at opening; an instant is a photo (iOS spec "What was learned").
- Ledger rulings that bind Android: markings printed on an object (film edge, instant edges) are pinned left-to-right, text the app writes follows the layout direction; dates follow the app's date locale, never a pinned pattern; grain uses a fixed seed per kind and five 8-bit alpha tiles at most, made only for the kinds needed; shared pieces live in `forms/` and a model uses them, never copies a neighbour.
- Weight and battery: "nothing animates at rest; each object … drawn once and reused (`drawWithCache` / a recorded `GraphicsLayer`); grain tiles generated once per kind and only for the kinds on screen." No `rememberInfiniteTransition`, `withFrameNanos`, `animate*AsState` inside a model; no `Modifier.blur`/`RenderEffect`; shadows are `BlurMaskFilter` paints (as `SpineCard.drawCardShadow` and the magnéto's `cast`).
- Two HWUI facts (`apps/android/CLAUDE.md`, "Two Compose facts"): no `BlendMode.DstIn` draw inside a `CompositingStrategy.Offscreen` layer (masks ride in the paint, or ink wear is paper-coloured speckles laid over the ink, as `DomainPostmark` does); a Robolectric NATIVE pixel test is a guard, not a proof of HWUI.
- Colours: `ThemeLiteralsTest` forbids `Color(0x…)`, literal corner radii and `.copy(fontSize = …)` in `features/` and `core/ui`. Physical materials (paper, kraft, plastic, string, metal, printing inks on them) live in palettes under `core/designsystem/objects/` (the `MagnetoColors` precedent); light and night share the materials, night multiplies each by `ObjectMaterials.DIM_NIGHT` (`0xDBDBDB`) and the cast shadow is `0x463016` at 0.30 by day, black at 0.62 at night (iOS `ObjectMaterials`). Inks and chrome come from `MaterialTheme.colorScheme` or `PebblesTheme.spine.colors`; the pebble's colour from its `StonePalette` (`StoneTones.spot/deep`). Night is `PebblesTheme.spine.colors.isNight`. No red anywhere.
- Type: object text never scales with font scale (the object is a picture with one TalkBack label). Every font size an object uses comes from `core/designsystem/objects/ObjectType.kt` (Task 7) or, for `classic`, the existing `SpineTypography`. Mono is the system monospace (`FontFamily.Monospace`), as iOS uses the system mono: no font file is added in this stack.
- Strings in `res/values/strings.xml` and `res/values-fr/strings.xml`, wording copied from iOS's `Localizable.xcstrings`; `LocalizationParityTest` keeps en/fr parity. Words printed as part of a material ("STOP", "A", "▸") are literals in Kotlin, not resources.
- Dates: formatted from skeletons through ICU, the iOS skeletons verbatim (`EEE`, `EEEEdMMMMy`, `EEEdMMMy`, `dMMMy`, `ddMMyyyy`, `ddMMyy`, `jmm`), via `android.icu.text.DateFormat.getInstanceForSkeleton(skeleton, locale)` with its `timeZone` set from the `ZoneId`. In the app the locale is `LocalConfiguration.current.locales[0]` and the zone `ZoneId.systemDefault()`. Tests that format dates run on Robolectric (ICU from android-all). A test asserts iOS's expected string verbatim first; if Robolectric's ICU data differs only in locale data (a comma, an abbreviation, a space before AM/PM), keep the Android ICU output as the expectation, write iOS's value beside it as `// iOS: "…"`, and list the difference in the part's PR body. Never change a format to imitate Apple's data.
- Konsist: `core` never imports `features`; no feature imports another. Everything of this stack lives under `features/path/objects/` except the excerpt (`core/model`, because `MomentDetail` uses it) and the palettes/type (`core/designsystem/objects/`). Debug-only code lives in `app/src/debug/kotlin/app/pbbls/android/`.
- Logging: `android.util.Log` with tag `"objects"` on every failure path; no empty catch; `runCatchingCancellable`, never a bare `catch (e: Exception)`.
- No refactor beyond what a task names. Data safety: no change (each PR body says `Data safety: no change`). No Kritik finding id and no `## Lab Note` in any PR body.
- Renders are on demand, not a gate: previews go in `app/src/screenshotTest/kotlin/app/pbbls/android/MomentObjectScreenshots.kt`; CI only compiles them.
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

Expected: every command exits 0; `./gradlew lint` reports no new finding (never `updateLintBaseline` to hide one you introduced). For a device run of the lab, copy `apps/android/secrets.properties` from the main checkout into the worktree first (gitignored; the APK crashes at launch without it).

## Review Focus

The inputs most likely to bite a person that the spec implies but the ported iOS tables do not cover, each pinned by a test in its owning task:

1. **A Path row and a detail of the same moment carrying different UTC offsets** (`+00:00` vs `+02:00`, or microseconds on one side): the snapshot must still be equal, or the opened object swaps model or reflows. Pinned by `snapshotIgnoresTimestampOffset` (Task 2).
2. **A description whose UTF-16 length passes 160 while its code-point count does not** (a hundred 🪨 then words): kept whole, as Postgres keeps it. Pinned by `supplementaryCharactersCountOnce` (Task 1).
3. **A photo that cannot be signed** (offline, no `LocalSnapURLCache` in the composition, a signing error): the object draws its bed, logs once, does not crash or retry in a loop. Pinned by `photoWithoutSigningDrawsTheBed` (Task 8).
4. **A right-to-left layout or font scale 2**: the object keeps the same size and stays one TalkBack node. Pinned by `sameBoundsAtFontScaleTwoAndRtl` in every model's UI test (Tasks 5, 10, 11, 13, 15, 17), through the shared helper of Task 6.
5. **A language with no region** (per-app language `fr` or `en` only, as Android's per-app picker sets it): every date skeleton formats without throwing and without falling back to an empty string. Pinned by `regionlessLocalesFormat` (Task 8).

---

## Part 1 — wire (`feat/1744-android-objects-wire`)

### Task 1: Decode `skin` and `excerpt`; the excerpt cut

**Files:**
- Modify: `apps/android/app/src/main/kotlin/app/pbbls/android/core/model/PathMoment.kt`, `core/model/MomentDetail.kt`
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/core/model/MomentExcerpt.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/core/model/MomentExcerptTest.kt`, `core/model/PebbleSkinWireTest.kt`, `core/model/PebbleSkinFixtures.kt`; modify `core/model/MomentProductionPayloadTest.kt` (two assertions), `core/model/MomentPayloadEncodingTest.kt` (one test)

**Interfaces:**
- Produces:
  - `PathMoment.excerpt: String? = null` (last property; JSON key `excerpt`).
  - `PathPebble.skin: String? = null`; `MomentPebble.skin: String? = null` (JSON key `skin`, a raw string: no enum, so any slug decodes).
  - `MomentDetail.toPathMoment()` now also sets `excerpt = MomentExcerpt.make(description)` and `pebble.skin = it.skin`.
  - `object MomentExcerpt { const val LIMIT = 160; fun make(description: String?, limit: Int = LIMIT): String? }`
  - `MomentReadService.COLUMNS` is **unchanged**: `pebble` is selected whole, so `pebble.skin` arrives with it (a test pins it).

- [ ] **Step 1: Write the failing tests.**
  - `PebbleSkinFixtures` (test source, `internal object`): iOS's `PebbleSkinFixtures` verbatim, as Kotlin raw strings, with **one change**: in `pathRow`, the soul's `"glyph_id": null` becomes `"glyph_id": "5b0e7a52-3c1f-4c1e-9a3e-2f1f4c7d9b10"`. Reason, as a KDoc line: `souls.glyph_id` is NOT NULL on the server (migration `20260919160000`), so the database never emits that null, and Android's `PathSoul.glyphId` is non-null; the iOS fixture's null is a hand edit. Everything else byte for byte (jsonb `"key": value` spacing inside `pebble`, compact row around it):
    - `fun pathRow(skinLiteral: String): String` =
      ```
      [{"id":"daa2a992-16d1-459a-90d0-e3d42fb863a9","name":"Coffee","happened_at":"2026-10-12T08:30:00+00:00","created_at":"2026-10-13T00:12:41.376669+00:00","first_snap_path":null,"pebble":{"id": "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", "skin": <skinLiteral>, "glyph": null, "souls": [{"id": "91034f33-4240-4842-8236-4d797c46ac30", "name": "Ana", "glyph_id": "5b0e7a52-3c1f-4c1e-9a3e-2f1f4c7d9b10"}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted"}, "intensity": 2, "visibility": "private", "positiveness": 1},"has_voice":false,"excerpt":"Coffee with Ana before the train."}]
      ```
    - `fun detailRow(skinLiteral: String): String` =
      ```
      {"id":"daa2a992-16d1-459a-90d0-e3d42fb863a9","user_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","name":"Coffee","description":"Coffee with Ana before the train.","happened_at":"2026-10-12T08:30:00+00:00","hidden_at":null,"created_at":"2026-10-13T00:12:41.376669+00:00","updated_at":"2026-10-13T00:12:41.376669+00:00","snaps":[],"pebble":{"id": "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", "skin": <skinLiteral>, "cards": [], "glyph": null, "souls": [{"id": "91034f33-4240-4842-8236-4d797c46ac30", "name": "Ana"}], "domains": [{"id": "574216e8-8a96-9059-b3de-cfa568b76016", "name": "Passions", "slug": "hobbies", "label": "Self-actualization"}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted", "color": "#8E4242"}, "intensity": 2, "created_at": "2026-10-13T00:12:41.550659+00:00", "emotion_id": "332cabe9-c76d-d737-bba6-f2d7024de808", "updated_at": "2026-10-13T00:12:41.550659+00:00", "visibility": "private", "collections": [], "positiveness": 1},"voice":null}
      ```
    - `fun detailRowWithoutSkin(): String` = `detailRow` with the `"skin": <skinLiteral>, ` entry removed (the absent-key shape).
    - `const val PATH_EXCERPTS` =
      ```
      [{"id":"da733068-331e-4152-b382-551fe60f1328","name":"Voice note on the train","happened_at":"2026-12-08T08:15:00+00:00","created_at":"2026-12-08T00:36:37.075622+00:00","first_snap_path":null,"pebble":null,"has_voice":true,"excerpt":"The rails hummed all the way to Lyon and I"},
       {"id":"1ef1025f-74da-4e82-939f-0edcbc94636b","name":"Quiet morning","happened_at":"2026-12-08T07:00:00+00:00","created_at":"2026-12-08T00:36:37.14683+00:00","first_snap_path":null,"pebble":null,"has_voice":false,"excerpt":null}]
      ```
  - `PebbleSkinWireTest` (decoder `Json { ignoreUnknownKeys = true }`, supabase-kt's default):
    - `path and detail decode every skin shape the database emits`: for literals `null`, `"instant"`, `"future-model"`, `"postcard"`, and each of `"classic" "instant" "old-print" "tag" "telegram" "cassette"`: `pathRow` pebble `skin` and `detailRow` pebble `skin` equal the decoded string (null for `null`); `detailRowWithoutSkin()` decodes with `skin == null`.
    - `excerpt decodes present null and absent`: `pathRow("null")` excerpt `"Coffee with Ana before the train."`; `PATH_EXCERPTS[1].excerpt == null`; a `path_moments` row with no `excerpt` key (reuse `PathMomentDecodingTest`'s rows, copied) decodes `excerpt == null`.
    - `a moment with no pebble keeps its excerpt`: `PATH_EXCERPTS[0].pebble == null`, `.excerpt == "The rails hummed all the way to Lyon and I"`.
    - `toPathMoment keeps skin and excerpt`: `detailRow("\"tag\"")` → `toPathMoment().pebble?.skin == "tag"`, `.excerpt == "Coffee with Ana before the train."`.
    - `the read service selects the whole pebble`: `MomentReadService.COLUMNS == "id, name, description, happened_at, created_at, snaps, pebble, voice"`.
  - `MomentProductionPayloadTest`: add to an existing test over `PATH_MOMENTS` and `V_MOMENTS_FULL_COMPLETED` (today's production shape, no `skin`, no `excerpt`): every decoded row's `excerpt == null` and every pebble's `skin == null`. Do not touch the captured strings.
  - `MomentPayloadEncodingTest`: `complete_pebble never sends a skin`: `MomentWireJson.encodeToString(PebbleCompletePayload.from(…))` and the `edit` payload (whatever factory the file already uses) contain no `"skin"` substring.
  - `MomentExcerptTest`: iOS `MomentExcerptTests` verbatim:
    - `make(null) == null`; `make("   ") == null`; `make(" \n\t ") == null`.
    - long sentence: `long = "The rails hummed all the way to Lyon and I watched the fields go by. ".repeat(7)`, `collapsed = long.trim(' ')`; excerpt non-null, `codePointCount ≤ 160`, `collapsed.startsWith(excerpt)`, and the character of `collapsed` right after the excerpt is `' '`.
    - word at the limit: `a160 = "a".repeat(160)`: `make(a160 + " b") == a160`; `a158 = "a".repeat(158)`: `make("x " + a158 + " b") == "x " + a158`.
    - no space: `make("x".repeat(300))` has 160 code points.
    - scalars: `make("🪨\u00E9".repeat(150))` has 160 code points and starts with `"🪨\u00E9🪨\u00E9"`.
    - flags: `make("🇫🇷".repeat(100)) == "🇫🇷".repeat(80)` (160 code points).
    - no-break space: `make("\u00A0a\u00A0\u00A0b\u00A0") == "\u00A0a\u00A0\u00A0b\u00A0"`; `make("\u00A0") == "\u00A0"`.
    - ASCII whitespace: `make("\u000Ca\u000B\r\nb\t") == "a b"`.
    - collapses: `make("  a\n\nb  ") == "a b"`.
    - short: `make("Coffee with Ana before the train.") == "Coffee with Ana before the train."`.
    - long note (iOS `snapshotFromSummaryAndDetailMatchLongNote`): the description `"We walked down to the fountain a little before the lights came on. Ana had brought a thermos of tea and Elio a bag of small oranges. Nobody said much for a while, and it was good not to have to. A child ran circles around the basin until her father caught her by the hood."` gives `"We walked down to the fountain a little before the lights came on. Ana had brought a thermos of tea and Elio a bag of small oranges. Nobody said much for a"`.
    - **Review Focus 2**, `supplementaryCharactersCountOnce`: `make("🪨".repeat(100) + " tail")` returns the input unchanged (105 code points, 205 UTF-16 units).
- [ ] **Step 2: Run, expect failure.** `(cd apps/android && ./gradlew :app:testDebugUnitTest --tests 'app.pbbls.android.core.model.*')` → compile errors (`excerpt`, `skin`, `MomentExcerpt` unresolved).
- [ ] **Step 3: Implement.** Add the three properties with defaults, extend `toPathMoment()`, and `MomentExcerpt` exactly as below (port of `MomentExcerpt.swift` = SQL `private.excerpt`):

  ```kotlin
  object MomentExcerpt {
      const val LIMIT = 160
      private const val SPACE = 0x20
      // space, tab, line feed, carriage return, form feed, vertical tab; nothing else (no NBSP)
      private val WHITESPACE = setOf(0x20, 0x09, 0x0A, 0x0D, 0x0C, 0x0B)

      fun make(description: String?, limit: Int = LIMIT): String? {
          if (description == null || limit <= 0) return null
          val collapsed = ArrayList<Int>(description.length)
          var pendingSpace = false
          description.codePoints().forEach { cp ->
              if (cp in WHITESPACE) {
                  pendingSpace = collapsed.isNotEmpty()
              } else {
                  if (pendingSpace) collapsed.add(SPACE)
                  pendingSpace = false
                  collapsed.add(cp)
              }
          }
          if (collapsed.isEmpty()) return null
          if (collapsed.size <= limit) return string(collapsed)
          val head = collapsed.subList(0, limit + 1)
          val space = head.lastIndexOf(SPACE)
          // collapsed holds no run of spaces and never starts with one, so the cut needs no trim
          return if (space < 0) string(collapsed.subList(0, limit)) else string(head.subList(0, space))
      }

      private fun string(codePoints: List<Int>): String =
          StringBuilder(codePoints.size).apply { codePoints.forEach { appendCodePoint(it) } }.toString()
  }
  ```
  KDoc: say it mirrors `private.excerpt` in `20261214120000_pebble_skin.sql` and iOS `MomentExcerpt.make`, and "change all three together".
- [ ] **Step 4: Run the task's tests, then the gates.** Expected: PASS.
- [ ] **Step 5: Commit**
  ```bash
  git add apps/android/app/src/main/kotlin/app/pbbls/android/core/model apps/android/app/src/test/kotlin/app/pbbls/android/core/model
  git commit -m "feat(android): read a pebble's card model and a moment's excerpt

  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
  ```

### Task 2: The snapshot and the model specs

**Files:**
- Create in `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/objects/logic/`: `MomentObjectSnapshot.kt`, `MomentObjectSpec.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/objects/logic/MomentObjectSnapshotTest.kt`, `ObjectSnapshots.kt` (test helper)

**Interfaces:**
- Consumes (Task 1): `PathMoment.excerpt`, `PathPebble.skin`, `MomentPebble.skin`, `MomentExcerpt.make`, `PebbleSkinFixtures`.
- Produces:
  ```kotlin
  /** A soul as a model reads it; its mark comes from the context's soulsById. */
  @Immutable data class ObjectSoul(val id: String, val name: String)

  /** Port of iOS MomentObjectSnapshot. Hosts key on momentId, never on the snapshot. */
  @Immutable data class MomentObjectSnapshot(
      val momentId: String,
      val pebbleId: String?,          // null: no pebble yet, the object is unsealed
      val name: String?,
      val happenedAt: Instant,        // an Instant, never an OffsetDateTime: offsets must not break equality
      val photoPath: String?,         // first photo's storage prefix, as PathMoment.firstSnapPath
      val photoRatio: Float?,         // probed width / height; null while pending
      val excerpt: String?,
      val hasVoice: Boolean,
      val intensity: Int,             // 2 for a moment with no pebble
      val positiveness: Int,          // 0 for a moment with no pebble
      val emotion: EmotionRef?,
      val glyph: PebbleGlyph?,
      val souls: List<ObjectSoul>,    // server order
  ) {
      val hasPhoto: Boolean            // photoPath != null
      val hasPebble: Boolean           // pebbleId != null
      val valence: Valence             // Valence.fromOrDefault(positiveness, intensity)
      val soulIds: List<String>        // souls' ids lowercased
      val stoneSeed: Long              // UuidHash.fnv1a(pebbleId ?: momentId), SpinePebble's seed
      fun withRatio(ratio: Float?): MomentObjectSnapshot
      companion object {
          fun from(moment: PathMoment, ratio: Float?): MomentObjectSnapshot
          fun from(detail: MomentDetail, ratio: Float?): MomentObjectSnapshot   // souls from detail.pebble.souls; excerpt = MomentExcerpt.make(description); photoPath = sortedSnaps.first().storagePath
      }
  }
  ```
  ```kotlin
  enum class PhotoNeed { REQUIRED, FORBIDDEN, EITHER }
  data class MomentObjectNeeds(val photo: PhotoNeed, val words: Boolean, val voice: Boolean) {
      fun metBy(snapshot: MomentObjectSnapshot): Boolean   // photo rule && (!words || excerpt != null) && (!voice || hasVoice)
  }
  /** The materials a model draws; tiles are made only for these (Task 7). */
  enum class ObjectGrain { PAPER, FIBRE, KRAFT, PLASTIC }
  /** A card model as data: what resolve, the proposal and the lab read. Drawing is Task 4's MomentObject. */
  data class MomentObjectSpec(
      val slug: String,
      @StringRes val displayName: Int,
      val needs: MomentObjectNeeds,
      val grains: Set<ObjectGrain> = emptySet(),
      val wearsCardShell: Boolean = false,
  )
  ```
  `ObjectSnapshots` (test helper, `internal object`): `fun snapshot(photo: Boolean, words: Boolean, voice: Boolean, pebble: Boolean = true, intensity: Int = 2, positiveness: Int = 1, ratio: Float? = if (photo) 1.5f else null): MomentObjectSnapshot` (photo path `"owner/moment/photo.jpg"`, excerpt `"A few words."`, name `"A moment"`, happenedAt `Instant.ofEpochSecond(1_791_000_000)`, random UUID ids) and `fun moment(photo: Boolean, words: Boolean, voice: Boolean, pebble: Boolean = true, skin: String? = null): PathMoment` built the same way. Tasks 3–17 use it.

- [ ] **Step 1: Write the failing tests** (`MomentObjectSnapshotTest`), ports of iOS `MomentObjectsTests` "Snapshot" and "Bare moments", `MomentObjectContractTests` seed/valence:
  - `a Path row and its detail give the same snapshot`: `from(pathRow("\"classic\"")[0], null) == from(detailRow("\"classic\""), null)`; its `excerpt == "Coffee with Ana before the train."`; `souls.map { it.name } == listOf("Ana")`.
  - `a Path soul's glyph id never makes the snapshot differ`: same with `pathRow("null")` (its soul carries a glyph id; `detailRow` has none).
  - **Review Focus 1**, `snapshotIgnoresTimestampOffset`: the `detailRow("null")` string with `"happened_at":"2026-10-12T08:30:00+00:00"` replaced by `"happened_at":"2026-10-12T10:30:00.000+02:00"` gives a snapshot equal to the `pathRow("null")` one.
  - `a moment with no pebble`: `from(PathMoment(id, name = null, happenedAt, createdAt, firstSnapPath = "owner/moment/photo.jpg", pebble = null), 1.5f)`: `intensity == 2`, `positiveness == 0`, `!hasPebble`, `valence == Valence.NEUTRAL_MEDIUM`, `emotion == null`, `glyph == null`, `souls.isEmpty()`, `hasPhoto`, `photoRatio == 1.5f`.
  - `the stone seed is the Spine stone's`: a pebble row's `stoneSeed == UuidHash.fnv1a(pebble.id)`; a bare row's `== UuidHash.fnv1a(moment.id)`; the seed from `detailRow("null")` equals the seed from `pathRow("null")`.
  - `the valence is the pebble's`: for `(intensity, positiveness)` in `(1,-1) (2,0) (3,1) (1,1) (3,-1)`: `snapshot.valence == Valence.fromOrDefault(positiveness, intensity)`.
  - `bare snapshots agree` (iOS `bareSnapshotsAgree`, payloads verbatim from iOS `MomentFixtures` and `MomentObjectsTests`):
    - photo-only row: `[{"id": "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c", "name": null, "happened_at": "2026-10-11T19:04:51+00:00", "created_at": "2026-10-11T19:05:02.004+00:00", "first_snap_path": "5f0e1d2c-3b4a-4958-8776-655443322110/b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "pebble": null}]` and detail `{"id": "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110", "name": null, "description": null, "happened_at": "2026-10-11T19:04:51+00:00", "hidden_at": null, "created_at": "2026-10-11T19:05:02.004+00:00", "updated_at": "2026-10-11T19:05:02.004+00:00", "snaps": [{"id": "b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "storage_path": "5f0e1d2c-3b4a-4958-8776-655443322110/b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "sort_order": 0}], "pebble": null}`;
    - words-only row: `[{"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "name": "Quiet evening", "happened_at": "2026-09-30T21:15:07+00:00", "created_at": "2026-09-30T21:15:07.123456+00:00", "first_snap_path": null, "pebble": null, "has_voice": false, "excerpt": "Rain on the window."}]` and detail `{"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110", "name": "Quiet evening", "description": "Rain on the window.", "happened_at": "2026-09-30T21:15:07+00:00", "hidden_at": null, "created_at": "2026-09-30T21:15:07.123456+00:00", "updated_at": "2026-09-30T21:15:07.123456+00:00", "snaps": [], "pebble": null}`;
    - for each pair: both pebbles null; row snapshot == detail snapshot; `!hasPebble`. (The model assertions of this iOS test land in Task 3's `bareMomentsResolveAlike`.)
  - `needs are met by photo words and voice`: iOS table verbatim, rows `(photoNeed, words, voice, snapPhoto, snapWords, snapVoice, met)`: `(REQUIRED,f,f,t,f,f,t) (REQUIRED,f,f,f,f,f,f) (FORBIDDEN,f,f,t,f,f,f) (FORBIDDEN,f,f,f,f,f,t) (EITHER,f,f,t,f,f,t) (EITHER,f,f,f,f,f,t) (EITHER,t,f,f,t,f,t) (EITHER,t,f,f,f,f,f) (EITHER,f,t,f,f,t,t) (EITHER,f,t,f,f,f,f) (FORBIDDEN,t,f,f,t,t,t) (FORBIDDEN,t,f,t,t,f,f) (REQUIRED,t,t,t,t,t,t) (REQUIRED,t,t,t,f,t,f)`.
- [ ] **Step 2: Run, expect failure** (`--tests 'app.pbbls.android.features.path.objects.*'`): unresolved references.
- [ ] **Step 3: Implement** the two files. `@Immutable` from `androidx.compose.runtime` is allowed in `logic/` (it is an annotation, no UI).
- [ ] **Step 4: Run the task's tests, then the gates.** PASS.
- [ ] **Step 5: Commit** `feat(android): the moment object snapshot and model specs` (+ the Co-Authored-By line).

### Task 3: The registry, `resolve` and the proposal

**Files:**
- Create in `features/path/objects/logic/`: `MomentObjects.kt`, `MomentObjectProposal.kt`
- Modify: `apps/android/app/src/main/res/values/strings.xml`, `values-fr/strings.xml` (six display names)
- Test: `features/path/objects/logic/MomentObjectProposalTest.kt`, `MomentObjectsTest.kt`, `MomentObjectStubs.kt` (test helper)

**Interfaces:**
- Consumes (Task 2): `MomentObjectSnapshot`, `MomentObjectSpec`, `MomentObjectNeeds`, `PhotoNeed`, `ObjectGrain`, `ObjectSnapshots`.
- Produces:
  ```kotlin
  object MomentObjects {
      val CLASSIC   = MomentObjectSpec("classic",   R.string.path_objects_name_classic,   MomentObjectNeeds(PhotoNeed.EITHER, false, false), wearsCardShell = true)
      val INSTANT   = MomentObjectSpec("instant",   R.string.path_objects_name_instant,   MomentObjectNeeds(PhotoNeed.REQUIRED, false, false), setOf(ObjectGrain.PAPER))
      val OLD_PRINT = MomentObjectSpec("old-print", R.string.path_objects_name_old_print, MomentObjectNeeds(PhotoNeed.REQUIRED, false, false), setOf(ObjectGrain.PAPER))
      val TAG       = MomentObjectSpec("tag",       R.string.path_objects_name_tag,       MomentObjectNeeds(PhotoNeed.EITHER, false, false), setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER))
      val TELEGRAM  = MomentObjectSpec("telegram",  R.string.path_objects_name_telegram,  MomentObjectNeeds(PhotoNeed.FORBIDDEN, true, false), setOf(ObjectGrain.FIBRE))
      val CASSETTE  = MomentObjectSpec("cassette",  R.string.path_objects_name_cassette,  MomentObjectNeeds(PhotoNeed.FORBIDDEN, false, true), setOf(ObjectGrain.PLASTIC, ObjectGrain.PAPER))
      /** Registry order: what resolve searches and the lab lists. Not the picker's order. */
      val all: List<MomentObjectSpec> = listOf(CLASSIC, INSTANT, OLD_PRINT, TAG, TELEGRAM, CASSETTE)
      fun resolve(slug: String?, snapshot: () -> MomentObjectSnapshot, among: List<MomentObjectSpec> = all): MomentObjectSpec
      fun resolve(slug: String?, snapshot: MomentObjectSnapshot, among: List<MomentObjectSpec> = all): MomentObjectSpec   // = resolve(slug, { snapshot }, among); what tests and the lab call
      fun drawsObject(moment: PathMoment, among: List<MomentObjectSpec> = all): Boolean
      fun grains(moments: List<PathMoment>, among: List<MomentObjectSpec> = all): Set<ObjectGrain>
      fun registered(slug: String): MomentObjectSpec?
      fun proposal(snapshot: MomentObjectSnapshot, domainSlugs: Set<String>): MomentObjectSpec
      fun allowed(snapshot: MomentObjectSnapshot): List<MomentObjectSpec>   // needs met, registry order, classic last
  }
  object MomentObjectProposal {
      val OLD_PRINT_DOMAINS: Set<String> = setOf("family", "identity", "spirituality")
      val TAG_DOMAINS: Set<String> = setOf("travel", "hobbies", "fitness")
      fun slug(hasPhoto: Boolean, hasWords: Boolean, hasVoice: Boolean, domainSlugs: Set<String>): String
      fun slug(snapshot: MomentObjectSnapshot, domainSlugs: Set<String>): String   // hasWords = snapshot.excerpt != null
  }
  ```
  Strings (en / fr, from iOS's catalogue): `path_objects_name_classic` Card / Carte · `path_objects_name_instant` Instant print / Instantané · `path_objects_name_old_print` Old print / Vieux tirage · `path_objects_name_tag` Tag / Étiquette · `path_objects_name_telegram` Telegram / Télégramme · `path_objects_name_cassette` Cassette / Cassette.

  The algorithms, exactly (iOS `MomentObjectProposal.slug`, `MomentObjects.resolve`):
  ```kotlin
  // MomentObjectProposal.slug(hasPhoto, hasWords, hasVoice, domainSlugs)
  if (!hasPhoto) return when { hasVoice -> MomentObjects.CASSETTE.slug; hasWords -> MomentObjects.TELEGRAM.slug; else -> MomentObjects.TAG.slug }
  if (domainSlugs.any { it in OLD_PRINT_DOMAINS }) return MomentObjects.OLD_PRINT.slug   // checked before TAG_DOMAINS
  if (domainSlugs.any { it in TAG_DOMAINS }) return MomentObjects.TAG.slug
  return MomentObjects.INSTANT.slug

  // MomentObjects.resolve(slug, snapshot, among)
  if (slug == CLASSIC.slug) return CLASSIC                  // a stored classic is a choice; no snapshot built
  val built = snapshot()
  if (slug != null) among.firstOrNull { it.slug == slug }?.takeIf { it.needs.metBy(built) }?.let { return it }
  return proposal(built, emptySet())                        // read paths never know domains

  // proposal(snapshot, domainSlugs): registered(MomentObjectProposal.slug(snapshot, domainSlugs))
  //   ?: CLASSIC.also { Log.e("objects", "proposal … is not registered; drawing classic") }   (searches `all`, never `among`)
  // drawsObject(moment, among): moment.firstSnapPath != null || resolve(moment.pebble?.skin, { MomentObjectSnapshot.from(moment, null) }, among) != CLASSIC
  // grains(moments, among): union of resolve(skin, snapshot, among).grains over moments whose skin != "classic"
  ```
  `MomentObjectStubs` (test helper): `PHOTO_STUB = MomentObjectSpec("test-photo", 0, MomentObjectNeeds(PhotoNeed.REQUIRED, false, false), setOf(ObjectGrain.KRAFT))`, `WORDS_STUB = MomentObjectSpec("test-words", 0, MomentObjectNeeds(PhotoNeed.EITHER, true, false))`, `BARE_STUB = MomentObjectSpec("test-bare", 0, MomentObjectNeeds(PhotoNeed.EITHER, false, false))`, `registry = listOf(MomentObjects.CLASSIC, PHOTO_STUB, WORDS_STUB, BARE_STUB)`.

- [ ] **Step 1: Write the failing tests**, iOS verbatim:
  - `MomentObjectProposalTest`:
    - `the proposal follows the rules in order`, rows `(photo, words, voice, domains) → slug`: `(f,f,t,{}) cassette`, `(f,t,t,{}) cassette`, `(f,t,f,{}) telegram`, `(f,f,f,{}) tag`, `(f,t,f,{family}) telegram`, `(t,f,f,{family}) old-print`, `(t,f,f,{identity}) old-print`, `(t,f,f,{spirituality}) old-print`, `(t,f,f,{travel}) tag`, `(t,f,f,{hobbies}) tag`, `(t,f,f,{fitness}) tag`, `(t,f,f,{travel,family}) old-print`, `(t,f,f,{work}) instant`, `(t,f,f,{}) instant`, `(t,t,t,{friends}) instant`.
    - `the proposal is always a registered model whose needs the moment meets`: over every photo × words × voice × domain set in `[{}, {family}, {travel}, {work}]`: `MomentObjects.registered(slug(snapshot, domains))` is non-null and `needs.metBy(snapshot)`.
    - `the snapshot overload reads the snapshot's photo words and voice`: same combinations, both overloads agree.
  - `MomentObjectsTest` (all use `ObjectSnapshots`):
    - `no slug draws the proposal`: `resolve(null, photo)` is `INSTANT`.
    - `an unknown slug draws the proposal`: `resolve("polaroid-from-the-future", nothing)` is `TAG`; `resolve("postcard", words)` is `TELEGRAM`.
    - `classic resolves to classic`: `resolve("classic", words+voice)` is `CLASSIC`, and the snapshot lambda is **not invoked** (a lambda that throws).
    - `unmet photo draws the proposal; met draws itself`: `resolve("test-photo", nothing, among = registry) == TAG`; with a photo `== PHOTO_STUB`.
    - `a model that needs words draws the proposal without an excerpt`: `resolve("test-words", nothing, registry) == TAG`; with words `== WORDS_STUB`.
    - `a known model whose needs are unmet draws the proposal for the content`: `instant` on (no photo, words) → `TELEGRAM`; `telegram` on photo → `INSTANT`; `cassette` on nothing → `TAG`; `old-print` on voice only → `CASSETTE`.
    - `a known model whose needs are met draws itself`: `tag` on photo → `TAG`; `cassette` on voice → `CASSETTE`.
    - `no slug and an unknown slug draw the proposal; only classic draws classic`: for `(photo)→INSTANT, (words)→TELEGRAM, (voice)→CASSETTE, (nothing)→TAG`: `resolve(null)`, `resolve("future-model")` give it; `resolve("classic")` gives `CLASSIC`.
    - `a moment with no pebble draws its proposal`: bare words → `TELEGRAM`, bare photo (ratio 1.5) → `INSTANT`, bare voice → `CASSETTE`, bare nothing → `TAG`; `drawsObject` true for all four.
    - `bareMomentsResolveAlike`: Task 2's two bare pairs: `resolve(null, row) == resolve(null, detail)`; the words pair resolves `TELEGRAM`.
    - `bare moments make their proposals' grains`: `grains([bare photo, bare words]) == setOf(PAPER, FIBRE)`.
    - `a pebble draws an object unless it stored classic and has no photo`: `drawsObject(nothing)`, `drawsObject(words, skin = "instant")`, `drawsObject(photo, skin = "classic")` true; `drawsObject(words+voice, skin = "classic")` false.
    - `drawsObject over stubs`: with `registry`: `(no photo, "test-bare")` true, `(no photo, "classic")` false, `(no photo, null)` true, `(no photo, "future-model")` true, `(photo, null)` true, `(photo, "test-bare")` true.
    - `a week with no stored model makes its proposals' grains`: `grains([photo, words, voice]) == setOf(PAPER, FIBRE, PLASTIC)`; `grains([nothing with skin "classic"])` is empty; `grains([photo "classic", photo "test-photo"], registry) == setOf(KRAFT)`; `grains([photo null, photo "classic", photo "tag"]) == setOf(KRAFT, FIBRE, PAPER)`.
    - `allowed`: photo → `["instant","old-print","tag","classic"]`; words → `["tag","telegram","classic"]`; voice → `["tag","cassette","classic"]`.
    - `registered`: `registered("telegram") == TELEGRAM`, `registered("classic") == CLASSIC`, `registered("future-model") == null`.
    - `the proposal weighs domains only with a photo`: photo+words: `{family}` → `OLD_PRINT`, `{travel}` → `TAG`, `{}` → `INSTANT`; words only `{family}` → `TELEGRAM`.
    - `every registered slug is unique and every display name is set`: slugs distinct; `displayName != 0` for each.
    - `only classic wears the card shell`: `all.filter { it.wearsCardShell } == listOf(CLASSIC)`.
    - `the registry is iOS's, in iOS's order`: `all.map { it.slug } == listOf("classic","instant","old-print","tag","telegram","cassette")` (tests may write slugs; `src/main` writes them only in `MomentObjects`).
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement** both files and the strings.
- [ ] **Step 4: Run the task's tests (and `LocalizationParityTest`), then the gates.** PASS.
- [ ] **Step 5: Commit** `feat(android): resolve a moment's card model and its proposal as ios does` (+ Co-Authored-By).

---

## Part 2 — contract (`feat/1744-android-objects-contract`)

### Task 4: The drawing contract, sizes, frame and raster

**Files:**
- Create in `apps/android/app/src/main/kotlin/app/pbbls/android/features/path/objects/`: `MomentObject.kt`, `MomentObjectDrawings.kt`, `forms/ObjectSizes.kt`, `forms/ObjectFrame.kt`, `forms/ObjectRaster.kt`, `forms/ObjectPhotoSource.kt`
- Test: `features/path/objects/forms/ObjectSizesTest.kt`, `features/path/objects/MomentObjectContractTest.kt`

**Interfaces:**
- Consumes: Task 2–3 types; `CardSizes` (`features/path/spine/logic/CardSize.kt`), `CardLayout.cardWidth(maxWidth: Dp)`, `PeopleLines.NAMED_IN_FULL`, `SoulWithGlyph`, `EmotionPalette`, `LocalSnapURLCache`.
- Produces:
  ```kotlin
  enum class MomentObjectForm { PATH, OPENED }

  /** What a model takes beyond its snapshot (port of iOS MomentObjectContext). */
  @Immutable data class MomentObjectContext(
      val palette: EmotionPalette?,                          // null: a bare moment or an unknown emotion
      val soulsById: Map<String, SoulWithGlyph> = emptyMap(), // names (they win over the snapshot's) and glyphs
      val soulOrder: List<String> = emptyList(),             // persons-of-the-week order
      val namedInFull: Int = PeopleLines.NAMED_IN_FULL,      // classic only: 3 on the Path, 8 opened; models use their own count
      val form: MomentObjectForm = MomentObjectForm.PATH,
      val markLanding: Float = 1f,                           // 0 absent … 1 laid; only the completion's print moves it (stack 3)
      val photos: ObjectPhotoOverride? = null,               // lab and previews only
  )

  /** A photo standing in where nothing is signed (the lab, previews), by storage path. */
  fun interface ObjectPhotoOverride { fun image(path: String): ImageBitmap? }

  /** A card model drawn (port of the iOS MomentObject protocol). No state, no service, no coroutine. */
  interface MomentObject {
      val spec: MomentObjectSpec
      /** Width over height for this snapshot and its photo ratio. */
      fun aspect(snapshot: MomentObjectSnapshot): Float
      /** Draws the snapshot at [width]; the same composable at Path and opened size. */
      @Composable fun Draw(snapshot: MomentObjectSnapshot, width: Dp, context: MomentObjectContext, modifier: Modifier)
  }

  object MomentObjectDrawings {
      /** Every drawn model, by slug. Each model part adds its line. */
      val all: Map<String, MomentObject>
      fun of(spec: MomentObjectSpec): MomentObject?
  }

  object ObjectSizes {
      const val RATIO_MIN = 0.5f; const val RATIO_MAX = 2f
      const val MIN_PATH_WIDTH = 120f
      fun clampedRatio(ratio: Float?): Float                   // null, non-finite or ≤ 0 → CardSizes.PENDING_RATIO
      fun pathWidth(aspect: Float, intensity: Int, column: Float, slug: String = ""): Float
      fun openedWidth(available: Dp): Dp                       // CardLayout.cardWidth(available)
      fun firstBadAspect(slug: String): Boolean                // true once per slug per process (synchronized)
  }

  /** Room round an object, in dp, for what it draws past its bounds (shadows, tilts). */
  @Immutable data class ObjectInsets(val top: Float = 0f, val leading: Float = 0f, val bottom: Float = 0f, val trailing: Float = 0f)

  /** An object's frame: font scale pinned to 1 (the object is a picture), content as given. */
  @Composable fun ObjectFrame(content: @Composable () -> Unit)

  /** The object's last modifier: one offscreen hardware layer grown by [room], so a still object is one texture while the Path scrolls. */
  fun Modifier.objectRaster(room: ObjectInsets = ObjectInsets()): Modifier

  /** The object read as one picture: parts cleared, [label] as its description, role Image. */
  fun Modifier.objectImage(label: String): Modifier
  ```
  `pathWidth` is iOS `ObjectSizes.pathWidth` exactly: `share` 0.84 / 0.92 / 1.0 for intensity ≤1 / 2 / ≥3; an unusable aspect (not finite or ≤ 0) logs once per slug (`firstBadAspect`) and uses `CardSizes.PENDING_RATIO`; `capped = cap × max(usable, MIN_PATH_WIDTH / cap)`; `floored = max(min(share × column, capped), min(CardSizes.MIN_WIDTH, column))`; returns `min(floored, capped)`.
  `ObjectFrame` provides `LocalDensity` as `Density(density.density, fontScale = 1f)`. `objectRaster` is built like `MagnetoPart` (`features/path/voice/machine/magneto/MagnetoRelief.kt`): the layer is the object's size grown by `room` (each side rounded up to a whole dp), `graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }`, the content placed back at its slot, so room grows the layer and never the layout. `objectImage` is `clearAndSetSemantics { contentDescription = label; role = Role.Image }`.

- [ ] **Step 1: Write the failing tests.**
  - `ObjectSizesTest`, iOS `ObjectSizesTests` verbatim (column 361): `clampedRatio(null) == 1`, `(4f) == 2`, `(0.2f) == 0.5`, `(NaN) == 1`, `(+∞) == 1`, `(0f) == 1`, `(-2f) == 1`, `(1.5f) == 1.5`; `pathWidthNeverExceedsColumn` (aspects 0.5, 0.75, 1, 1.3, 1.5, 2, 3 × intensity 1…3: ≤ 361); `pathHeightIsCapped` (aspect 0.5: `width / 0.5 ≤ CardSizes.cap(i) + 0.001`); `pathWidthGrowsWithIntensity` (aspect 1.3: w1 < w2 ≤ w3); `openedWidth` (`openedWidth(x.dp) == CardLayout.cardWidth(x.dp)` for 320, 393, 440, 1024); `unusableAspect` (0, −1, NaN, +∞, −∞: finite, > 0, equal to `pathWidth(CardSizes.PENDING_RATIO, …)`); `tallObjectKeepsAWidth` (aspects 0.01, 0.1, 0.3: ≥ 120 and `width / max(aspect, 120 / cap) ≤ cap + 0.001`; column 100 → ≤ 100); `a bad aspect is logged once per model` (`firstBadAspect(s)` true then false; after `pathWidth(NaN, 2, 361f, s)` still false).
  - `MomentObjectContractTest`: `a context built without a landing has its mark laid` (`MomentObjectContext(palette = null).markLanding == 1f`); `every drawn model is registered under its own slug` (`MomentObjectDrawings.all.all { (slug, model) -> model.spec.slug == slug && MomentObjects.registered(slug) == model.spec }`).
  - Robolectric `ObjectFrameTest` (`@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])`, `@GraphicsMode(NATIVE)`, `createComposeRule()`): a `Text("Abc", fontSize = 10.sp)` inside `ObjectFrame` has the same height under `LocalDensity` fontScale 1 and fontScale 2.
- [ ] **Step 2: Run, expect failure. Step 3: Implement.** `MomentObjectDrawings.all` is empty in this task except as Task 5 fills it.
- [ ] **Step 4: Run, PASS; gates.**
- [ ] **Step 5: Commit** `feat(android): the moment object contract and how hosts size an object` (+ Co-Authored-By).

### Task 5: `classic` on the contract

**Files:**
- Create: `features/path/objects/ClassicObject.kt`, `features/path/card/CardSlip.kt`
- Modify: `features/path/card/CardRecto.kt` (calls `CardSlip`), `features/path/objects/MomentObjectDrawings.kt` (registers classic)
- Test: `features/path/objects/ClassicObjectTest.kt`, `features/path/objects/ClassicObjectUiTest.kt`

**Interfaces:**
- Consumes: Task 4's contract; `SpineCardFace` (`features/path/spine/SpineCard.kt:323`), `SpineCardShell`, `CardSizes`, `CardLayout.U_DIVISOR`, `PeopleLine`/`PeopleLines`, `CalendarLabels.shortWeekday`, `ReferenceStrings.referenceName`, `CARD_GLYPH_UNITS`, `EntryTypes`, `StoneTones.spot`.
- Produces:
  ```kotlin
  internal object ClassicObject : MomentObject {
      override val spec = MomentObjects.CLASSIC
      override fun aspect(snapshot: MomentObjectSnapshot): Float   // CardSizes.size(intensity, photoRatio, Float.MAX_VALUE): width / height
      fun u(width: Dp, form: MomentObjectForm): Dp                 // PATH: min(width / 70, 4.4.dp); OPENED: width / CardLayout.U_DIVISOR
      @Composable override fun Draw(snapshot: MomentObjectSnapshot, width: Dp, context: MomentObjectContext, modifier: Modifier)
  }
  /** The opened page's photo-less face (F3): the name in the valence's cut on the stock. Moved out of CardRecto unchanged. */
  @Composable internal fun CardSlip(name: String, valence: Valence, spot: Color, u: Dp, modifier: Modifier = Modifier)
  ```
  The face is `SpineCardFace` as the hosts draw it today: `moment = snapshot.toCardMoment()` (an internal `PathMoment` built from the snapshot's ids, name, `happenedAt` at UTC, `firstSnapPath`, `hasVoice` and a `PathPebble(intensity, positiveness, emotion, glyph)` when `hasPebble`; souls empty, since the people strip is passed in), `ratio = photoRatio ?: CardSizes.PENDING_RATIO`, photo URLs signed through `LocalSnapURLCache` as `SpinePebble` does (the lab has no cache: the tinted field shows, as in the Spine previews), weekday and time in `ZoneId.systemDefault()` and the configuration locale as `CardRecto` computes them, `emotionName` through `ReferenceStrings`, the people strip as `SpinePebble`'s lambda with `PeopleLines.of(snapshot.soulIds, context.soulOrder, locale, context.namedInFull)`, `slip = CardSlip(…)` when `form == OPENED && !hasPhoto`, `marksVoice = form == PATH`. The shell stays the host's (`wearsCardShell`); hosts are **not** changed in this stack (the Path moves in stack 3, the opened page in stack 4, where the leaf leaves).

- [ ] **Step 1: Move the slip.** Cut the slip lambda body out of `CardRecto` into `CardSlip` with no change of value, call it from `CardRecto`. Run `--tests 'app.pbbls.android.features.path.card.*'` and the existing `PebbleCardScreenshots` compile: PASS. Commit alone: `quality(android): move the held card's slip into its own composable` (+ Co-Authored-By).
- [ ] **Step 2: Write the failing tests.**
  - `ClassicObjectTest`, iOS `ClassicObjectTests` "Aspect" and "Forms" verbatim: `classic's aspect is the Spine card's at its intensity's cap` (intensity 1…3 × ratio `2/3, 1, 16/9, null`: `abs(aspect − size.width / size.height) < 1e-4` with `size = CardSizes.size(i, r, Float.MAX_VALUE)`); `a portrait photo makes a taller card than a landscape one` (portrait < square(null) < landscape at intensity 2); `units by form` (`u(280.dp, PATH) == 4.dp`, `u(400.dp, PATH) == 4.4.dp`, `u(350.dp, OPENED) == 5.dp`); `a seeded open keeps the model the Path drew`, Android form: for skin literals `null`, `"classic"`, `"future-model"`, `"test-words"`: `resolve(row.pebble?.skin, from(row, null), registry) == resolve(detail.pebble?.skin, from(detail, null), registry)` over `PebbleSkinFixtures` (`registry` from `MomentObjectStubs`).
  - `ClassicObjectUiTest` (Robolectric NATIVE, `PebblesTestHarness { PebblesTheme { … } }`): `draws the moment's name on the Path` (a fixture with a photo and name "Le toit": node with text "Le toit" exists); `the opened form of a photo-less moment shows the slip` (name shown once, as a heading); **Review Focus 4** `sameBoundsAtFontScaleTwoAndRtl` via Task 6's helper `assertObjectStable(ClassicObject, snapshot)` (write the helper in this task's test if Task 6 is not merged yet, then move it).
- [ ] **Step 3: Implement** `ClassicObject`, register it in `MomentObjectDrawings.all`.
- [ ] **Step 4: Run, PASS; gates.** The existing Spine and held-card tests are untouched and green (no visible change).
- [ ] **Step 5: Commit** `feat(android): draw the classic card through the moment object contract` (+ Co-Authored-By).

### Task 6: The Object Lab, fixtures, and the decision

**Files:**
- Create in `apps/android/app/src/debug/kotlin/app/pbbls/android/`: `ObjectLabActivity.kt`, `ObjectLabContent.kt`, `ObjectFixtures.kt`, `ObjectLabPhotos.kt`
- Modify: `apps/android/app/src/debug/AndroidManifest.xml` (one activity), `docs/decisions/log.md` (one entry), `apps/android/CLAUDE.md` (divergence table: one row; "Path rendering": one line naming the Object Lab beside the Spine and Voice labs)
- Create: `apps/android/app/src/screenshotTest/kotlin/app/pbbls/android/MomentObjectScreenshots.kt`
- Test: `apps/android/app/src/test/kotlin/app/pbbls/android/features/path/objects/ObjectLabContentTest.kt`, `features/path/objects/ObjectUiAssertions.kt`

**Interfaces:**
- Consumes: Tasks 2–5; `SpineFixtureWeek` (souls, glyphs, emotions, palettes, zone `Europe/Paris`), `SpineCardShell`.
- Produces:
  - `internal object ObjectFixtures` (port of iOS `ObjectReferenceFixtures`, same titles, ids `"00000000-0000-4000-f0b2-%012d"`, date `2026-07-11T22:40:00+02:00`):
    ```kotlin
    enum class Photo(val path: String, val ratio: Float) { PORTRAIT("lab/portrait", 2f / 3), SQUARE("lab/square", 1f), LANDSCAPE("lab/landscape", 1.5f) }
    fun photo(photo: Photo, intensity: Int = 2, pebble: Boolean = true): MomentObjectSnapshot   // ids 1..3; titles "Mara on the seawall" (pos 0, peaceful, 1 soul), "The last evening" (−1, sad, 2), "Forest walk, all of us" (1, joyful, 4)
    fun noPhotoWords(pebble: Boolean = true): MomentObjectSnapshot   // id 10, "Said no to the extra project", pos 0, proud, excerpt = MomentExcerpt.make(NOTE)
    fun noPhotoVoice(pebble: Boolean = true): MomentObjectSnapshot   // id 11, "Grandma’s call went quiet", pos −1, sad, voice
    fun coverage(pebble: Boolean): List<MomentObjectSnapshot>        // the three photos, then words, then voice
    val longest: MomentObjectSnapshot                                // id 12, LONG_TITLE, landscape, pos 1, intensity 3, joyful, 8 souls, excerpt of NOTE
    fun longest(photo: Photo?): MomentObjectSnapshot                 // id 15, excerpt of NOTE + " " + NOTE
    fun words(id: Int, name: String?, note: String?, souls: Int = 0, positiveness: Int = 0, emotion: String = "peaceful"): MomentObjectSnapshot   // ids from 20
    fun voice(id: Int, name: String?, souls: Int = 0, photo: Photo? = null, positiveness: Int = -1, emotion: String = "sad"): MomentObjectSnapshot   // ids from 30
    val emojiTitle: MomentObjectSnapshot                             // id 13, "🎉🎉🎉", landscape, pos 1, joyful, 2 souls
    val noGlyph: MomentObjectSnapshot                                // id 14, "Bruno asleep on my feet", portrait, pos 0, intensity 1, peaceful, 1 soul, glyph null
    val LONG_TITLE: String   // "We took the long way round the harbour and ".repeat(3).take(120).trim()
    val NOTE: String         // "We walked until the path ran out, then sat on the rocks and shared the last of the bread. Nobody said much, and that was the best part of the day."
    fun context(snapshot: MomentObjectSnapshot, form: MomentObjectForm = PATH, markLanding: Float = 1f): MomentObjectContext   // palette from SpineFixtureWeek, soulsById = SpineFixtureWeek.soulsById, photos = ObjectLabPhotos
    ```
    Souls are the first N of the fixture week's picnic ("Picnic on the square, the whole street"); emotions and palettes from `SpineFixtureWeek` by slug; a glyph is the one of the fixture moment with the same title, or of "Said no to the extra project" when the Android week has no such title (write which in a KDoc line).
  - `internal object ObjectLabPhotos : ObjectPhotoOverride` — the iOS lab's seawall scene (`apps/ios/Pebbles/Features/Path/Objects/Debug/MomentObjectLabPhotos.swift`) drawn once into three `ImageBitmap`s (400×600, 500×500, 600×400) with `android.graphics.Canvas`; `image(path)` returns the one for `Photo.*.path`, else null.
  - `@Composable internal fun ObjectLabContent(night: Boolean, fontScale: Float, form: MomentObjectForm, modifier: Modifier = Modifier)`: for every spec in `MomentObjects.all` (registry order) that `MomentObjectDrawings.of` draws, every fixture of `coverage(true) + coverage(false) + listOf(longest, emojiTitle, noGlyph)` whose needs it meets, drawn at `ObjectSizes.pathWidth(aspect, intensity, column)` (column = available width − 32 dp) or `ObjectSizes.openedWidth`, wrapped in `SpineCardShell` when `spec.wearsCardShell`; a "Proposals" section drawing each fixture as `resolve(null, …)`; a header naming the model (`stringResource(spec.displayName)`) and the fixture. Night and font scale are applied by overriding `LocalConfiguration` (`uiMode` night bit, `fontScale`) above `PebblesTheme`.
  - `ObjectLabActivity` (`@AndroidEntryPoint ComponentActivity`): three toggles (paper/night, font 1/2, Path/opened) over `ObjectLabContent` in a `LazyColumn`; manifest entry label `Object Lab`, `taskAffinity="app.pbbls.android.objectlab"`, LAUNCHER, with the same comment style as `VoiceLabActivity`'s.
  - `ObjectUiAssertions` (test helper): `fun ComposeContentTestRule.assertObjectStable(model: MomentObject, snapshot: MomentObjectSnapshot, width: Dp = 300.dp)`: composes the model four times (fontScale 1 LTR, fontScale 2 LTR, fontScale 1 RTL, night), asserts identical root bounds and exactly one node with role `Image` and a non-empty content description (classic, whose label the host owns, is exempt from the node assertion: pass `expectsLabel = false`).
- [ ] **Step 1: Write the failing test** `ObjectLabContentTest` (Robolectric NATIVE): `ObjectLabContent(night = false, fontScale = 1f, form = PATH)` and `(true, 2f, OPENED)` compose without throwing and show the classic display name ("Card").
- [ ] **Step 2: Run, expect failure. Step 3: Implement** the four debug files and the manifest entry.
- [ ] **Step 4: Previews.** `MomentObjectScreenshots.kt`: `@PreviewTest` `ClassicObjects` over `@Preview(name = "paper")`, `@Preview(name = "night", uiMode = UI_MODE_NIGHT_YES)`, `@PreviewFrench`, `@PreviewLargeFont`, drawing `ObjectLabContent`'s classic rows for the three photos and words. A private `ObjectPreview(model, snapshot, form)` helper in that file is what later tasks reuse.
- [ ] **Step 5: The decision.** Append to `docs/decisions/log.md` (format of the existing entries; scope `android`): **"2026-12-20 — Android draws the moment objects as iOS does, hand-drawn in Compose; its lab is a debug launcher (#1744)"**: Context (iOS's six models, Android's mirror); Decision (Android decodes `skin`/`excerpt` tolerantly and resolves with iOS's registry rules, proposal and excerpt cut, tested on iOS's tables; the models are drawn in Compose `DrawScope` value for value, one composable per model at both sizes, one hardware layer per object, grain as generated alpha tiles; the object lab is a debug-only launcher activity, not a Settings row; dates in the system monospace); Why (the anti-goal of two looks for one moment; the magnéto precedent 2026-12-17; Android's lab convention); Consequences (a change to resolve, proposal or excerpt is owed on both phones and in SQL; the objects widen the magnéto's hand-drawn exception to these objects, controls around them stay stock); Supersedes none; Refs #1744, the Android spec, `features/path/objects/`. In `apps/android/CLAUDE.md`'s divergence table add one row: `| The object lab is a debug-only launcher activity (ObjectLabActivity), not a Settings row | #1744 |`.
- [ ] **Step 6: Run, PASS; gates.**
- [ ] **Step 7: Commit** `feat(android): the object lab, a debug launcher for moment objects` (+ Co-Authored-By).

---

## Part 3 — forms (`feat/1744-android-objects-forms`)

### Task 7: Materials, grain tiles and object type

**Files:**
- Create: `apps/android/app/src/main/kotlin/app/pbbls/android/core/designsystem/objects/ObjectMaterials.kt`, `core/designsystem/objects/ObjectType.kt`, `features/path/objects/forms/ObjectGrainTiles.kt`, `features/path/objects/forms/ObjectGrainLayer.kt`
- Modify: `app/src/debug/kotlin/app/pbbls/android/ObjectLabActivity.kt` (warms the tiles)
- Test: `features/path/objects/forms/ObjectGrainTilesTest.kt`, `core/designsystem/objects/ObjectTypeTest.kt`

**Interfaces:**
- Consumes: `ObjectGrain` (Task 2), `@DefaultDispatcher` (`di/DispatchersModule`).
- Produces:
  ```kotlin
  object ObjectMaterials {                    // port of iOS ObjectMaterials: the one place moment objects name a material colour
      fun hex(rgb: Long, alpha: Float = 1f): Color
      val DIM_NIGHT: Color                     // 0xDBDBDB
      fun dim(night: Boolean): Color           // DIM_NIGHT at night, White by day
      fun Color.dimmed(night: Boolean): Color  // channel-multiplied by dim(night), alpha kept
      fun cast(night: Boolean): Color          // night: black at 0.62; day: 0x463016 at 0.30
      val GRAIN_INK: Color; val FIBRE_INK: Color; val KRAFT_INK: Color; val KRAFT_LIGHT: Color; val PLASTIC_INK: Color; val SEPIA: Color   // 0x1A140D, 0x332E26, 0x40260F, 0xF4E6CB, 0x14161A, 0x704214
      fun grainInk(kind: ObjectGrain): Color
  }
  object ObjectType {                          // every object rank; sizes in sp under ObjectFrame (font scale 1)
      fun hand(size: TextUnit): TextStyle                  // Caveat, weight 600 (a variable instance, as ysabeauAt builds Ysabeau's)
      fun mono(size: TextUnit, weight: Int): TextStyle     // FontFamily.Monospace, weight clamped to 800, tabular
      fun caps(size: TextUnit, trackingEm: Float): TextStyle   // Inclusive Sans 600; the caller uppercases with the locale
      fun print(size: TextUnit, italic: Boolean): TextStyle    // Ysabeau 400
  }
  object ObjectGrainTiles {
      const val TILE = 512                     // px, ALPHA_8
      const val SCALE = 3f                     // px per dp the tile was designed for (iOS)
      enum class Pass { DARK, LIGHT }
      data class Key(val kind: ObjectGrain, val pass: Pass)
      val tiles: List<Key>                     // every kind's DARK, and KRAFT's LIGHT: five
      fun tile(kind: ObjectGrain, pass: Pass = Pass.DARK): ImageBitmap?   // memoised (synchronized); a failure logged once and remembered
      fun tiles(kinds: Set<ObjectGrain>): List<Key>
      fun missing(kinds: Set<ObjectGrain>): List<Key>
      fun prewarm(kinds: Set<ObjectGrain>)     // blocking; call it on an injected background dispatcher
      fun make(key: Key): Bitmap?              // pure: one fixed seed per kind
      val memoCount: Int
      fun forgetTiles()                        // tests only
      fun opacity(kind: ObjectGrain): Float    // PAPER 0.10, FIBRE 0.11, KRAFT 0.5, PLASTIC 0.05
      fun lightOpacity(kind: ObjectGrain): Float   // KRAFT 0.35, others 0
      fun multiplies(kind: ObjectGrain): Boolean   // KRAFT only
  }
  /** Draws [kind]'s tile repeated over the given path or rect, tinted ColorFilter.tint(ink, SrcIn), in the kind's blend and opacity. */
  fun DrawScope.drawObjectGrain(kind: ObjectGrain, clip: Path?, night: Boolean)
  ```
  `make` ports `ObjectGrain.make`, `writeTooth` and `draw(strands)` from `apps/ios/Pebbles/Features/Path/Objects/Forms/ObjectGrain.swift` value for value: the seeds (`0x5041_5045_5200_0001` paper, `0x4649_4252_4500_0002` fibre, `0x4B52_4146_5400_0003` kraft, `0x504C_4153_5400_0004` plastic), SplitMix64, the tooth strengths (1, 0.55, 0.3, 1), the strand recipes (fibre 320 × 8…26 px × 0.6…1.1 × α 0.35…0.85, spread 0.18; kraft dark 170 × 4…12 × 0.6…1.1 × α 0.2…0.5, spread π; kraft light 150 × 4…12 × 0.6…1.2 × α 0.3…0.8, spread π), kraft's speck rate 0.004, and the wrap (periodic tooth, strands drawn again across the edges they cross), on an `ALPHA_8` `Bitmap` through `android.graphics.Canvas` with an antialiased `Paint`. The lab warms the tiles it shows with `withContext(defaultDispatcher) { ObjectGrainTiles.prewarm(kinds) }` (dispatcher injected into the activity; never `Dispatchers.*` outside `DispatchersModule`). A composable that draws before the tiles land asks `tile()` once in composition (`remember`), never inside a draw lambda.

- [ ] **Step 1: Write the failing tests.**
  - `ObjectGrainTilesTest` (Robolectric NATIVE; `forgetTiles()` in `@Before`): `a grain is made once and memoised` (each kind: `tile(k) === tile(k)`; `tile(k, LIGHT) != null` only for KRAFT); `every tile is square, 512 px, alpha 8, wider than 150 dp at its design scale` (`width == height == 512`, `config == ALPHA_8`, `rowBytes * height == 262_144`, `TILE / SCALE >= 150`); `the memo holds the five tiles and no more` (after asking every tile twice: `memoCount == 5`, `tiles.size == 5`); `prewarm makes only what is missing` (after `forgetTiles()`: `missing(setOf(KRAFT)) == listOf(Key(KRAFT, DARK), Key(KRAFT, LIGHT))`; after `prewarm(setOf(KRAFT))`, `missing` is empty; `tiles(emptySet())` is empty; `missing(setOf(KRAFT, FIBRE, PAPER))` before prewarm is the four non-plastic keys); `kraft's specks are opaque in the mask, and rare` (share of alphas ≥ 0.45 × 255 in (0, 0.02); share < 0.34 × 255 > 0.9); `every kind has its own pattern` (alpha arrays pairwise different); `every tile wraps without a seam` (per kind: mean absolute difference between the last and first column ≤ 1.25 × the mean between neighbouring inner columns + 0.5; same for rows).
  - `ObjectTypeTest` (Robolectric): `mono is the system monospace` (`mono(11.sp, 500).fontFamily == FontFamily.Monospace`, weight 500; `mono(11.sp, 900).fontWeight == FontWeight(800)`); `hand is Caveat 600`; `caps is Inclusive Sans 600 with its tracking in em`; `print is Ysabeau 400, italic when asked`.
- [ ] **Step 2: Run, expect failure. Step 3: Implement.**
- [ ] **Step 4: Run, PASS; gates** (`ThemeLiteralsTest` stays green: no literal outside `core/designsystem`).
- [ ] **Step 5: Commit** `feat(android): materials, grain and type for moment objects` (+ Co-Authored-By).

### Task 8: Words, dates, people, speech, photo, shadows

**Files:**
- Create in `features/path/objects/forms/`: `ObjectWords.kt`, `ObjectDates.kt`, `ObjectPeople.kt`, `ObjectSpeech.kt`, `ObjectPhoto.kt`, `ObjectCastShadows.kt`
- Modify: `res/values/strings.xml`, `res/values-fr/strings.xml` (`path_objects_speech_date_time`: `%1$s, %2$s` / `%1$s à %2$s`)
- Test: `features/path/objects/forms/ObjectWordsTest.kt`, `ObjectDatesTest.kt`, `ObjectPeopleTest.kt`, `ObjectSpeechTest.kt`, `ObjectPhotoTest.kt`, `ObjectCastShadowsTest.kt`

**Interfaces:**
- Consumes: Tasks 2–7; `PeopleLines`, `PeopleLine` (`PeopleLine.kt` composable), `NumberWords`, `R.string.path_spine_untitled`, `R.plurals.path_spine_others`, `R.string.path_spine_with_names`, `ReferenceStrings.referenceName`, `LocalSnapURLCache`, Coil `AsyncImage`.
- Produces:
  ```kotlin
  object ObjectWords {
      fun trimmedName(snapshot: MomentObjectSnapshot): String?            // trim(); null when blank
      fun isTitled(snapshot: MomentObjectSnapshot): Boolean
      fun title(snapshot: MomentObjectSnapshot, resources: Resources, locale: Locale): String   // name, else the emotion's name (ReferenceStrings), else "untitled" capitalised in locale
  }
  object ObjectDates {
      // each = android.icu DateFormat.getInstanceForSkeleton(skeleton, locale) with its zone; cached per (skeleton, locale, zone)
      fun shortWeekday(at: Instant, zone: ZoneId, locale: Locale): String   // "EEE", lowercased, a trailing "." dropped
      fun fullDate(at: Instant, zone: ZoneId, locale: Locale): String       // "EEEEdMMMMy"
      fun stampDate(at: Instant, zone: ZoneId, locale: Locale): String      // "EEEdMMMy"
      fun dayMonthYear(at: Instant, zone: ZoneId, locale: Locale): String   // "dMMMy"
      fun numericDate(at: Instant, zone: ZoneId, locale: Locale): String    // "ddMMyyyy"
      fun shortNumericDate(at: Instant, zone: ZoneId, locale: Locale): String // "ddMMyy"
      fun time(at: Instant, zone: ZoneId, locale: Locale): String           // "jmm"
  }
  data class ObjectPeopleLine(val line: PeopleLine, val names: Map<String, String>)
  object ObjectPeople {
      /** Souls whose name (context's first, then the snapshot's) is blank are dropped before folding. */
      fun line(snapshot: MomentObjectSnapshot, soulNames: Map<String, String>, order: List<String>, locale: Locale, namedInFull: Int): ObjectPeopleLine
  }
  /** The people line an object prints: each named soul's glyph and name, then "& N others"; never scales with font scale. */
  @Composable fun ObjectPeopleLine(snapshot: MomentObjectSnapshot, context: MomentObjectContext, namedInFull: Int, markSide: Dp, nameStyle: TextStyle, ink: Color, modifier: Modifier = Modifier)
  object ObjectSpeech {
      const val MEMO_LIMIT = 128
      val memoCount: Int
      fun label(modelName: String, snapshot: MomentObjectSnapshot, soulNames: Map<String, String>, soulOrder: List<String>,
                resources: Resources, locale: Locale, carries: Boolean, namedInFull: Int,
                dateLocale: Locale = locale, zone: ZoneId = ZoneId.systemDefault()): String
      fun closed(sentence: String): String
  }
  enum class ObjectPhotoLook { COLOUR, SILVER }
  /** The first photo cropped to [ratio]: the override's bitmap, else the signed original through Coil; a surfaceContainerHighest bed until then. Hidden from TalkBack. */
  @Composable fun ObjectPhoto(path: String, ratio: Float, look: ObjectPhotoLook, photos: ObjectPhotoOverride?, modifier: Modifier = Modifier)
  @Immutable data class ObjectShadowLayer(val opacity: Float, val radius: Float, val x: Float = 0f, val y: Float, val inset: Float = 0f) {
      val isContact: Boolean     // radius <= CONTACT_RADIUS
      companion object {
          const val CONTACT_RADIUS = 0.15f; const val REACH = 2f
          fun room(layers: List<ObjectShadowLayer>, u: Float, extra: ObjectInsets = ObjectInsets()): ObjectInsets
      }
  }
  /** An object's cast shadows behind [shape], in object units u, BlurMaskFilter paints in ObjectMaterials.cast(night); a contact layer is an offset fill. */
  fun DrawScope.drawObjectCastShadows(shape: Path, layers: List<ObjectShadowLayer>, u: Float, night: Boolean)
  ```
  `label` ports `ObjectSpeech.make` exactly: sentences = model name; title or emotion or "Untitled"; `path_objects_speech_date_time` of `fullDate` and `time` (in `dateLocale`, `zone`); "With …" (`path_spine_with_names` over `named` names joined by ", ", plus " " + the `path_spine_others` plural with the words when `others > 0`), omitted when nobody; the emotion only when titled; the trimmed excerpt when `carries`; each closed by `closed` and joined by " ". `closed`: unchanged when it ends in `.!?…`; `:;,` replaced by "." with the whitespace before it dropped; else "." appended. Memo keyed on everything the sentence reads, cleared whole at `MEMO_LIMIT`, under a lock. `room` ports iOS: per layer `blur = isContact ? 0 : REACH × radius`, `top = max(blur − y − inset)`, `bottom = max(blur + y − inset)`, `side = max(blur + |x| − inset)`, times `u`, plus `extra`; leading == trailing == side.

- [ ] **Step 1: Write the failing tests.**
  - `ObjectWordsTest` (Robolectric `qualifiers = "en"`): iOS `titleFallsBack`: name `"  Le toit \n"` → `"Le toit"`; name `"   "` with emotion slug `test-joy`, name `Joy` → `"Joy"`; no name, no emotion → `"Untitled"`; `isTitled("Le toit")`, not `" \n"`, not null.
  - `ObjectCastShadowsTest`: iOS `roomFromShadows` verbatim: layers `(0.8, 0.1, y 0.2)`, `(0.4, 0.65, y 0.7)`, `(1, 3.65, x 1, y 4.7, inset 3.3)`, `u = 2`, `extra.top = 1`: `bottom == 2 × (2 × 3.65 + 4.7 − 3.3)`; `top == 2 × max(2 × 0.65 − 0.7, 2 × 3.65 − 4.7 − 3.3) + 1`; `leading == trailing == 2 × (2 × 3.65 + 1 − 3.3)` (tolerance 1e-4); a lone contact layer `(1, 0.1, y 0.2)` at `u = 1`: `top == 0`, `bottom == 0.2`, `leading == 0`; `layers[0].isContact && !layers[1].isContact`.
  - `ObjectDatesTest` (Robolectric): Paris zone; `2026-07-11T22:40:00+02:00`: `stampDate(·, fr) + " · " + time(·, fr) == "sam. 11 juil. 2026 · 22:40"`; `2026-10-08T21:00:00+02:00`: `dayMonthYear(fr).uppercase(fr) == "8 OCT. 2026"`, `time(fr) == "21:00"`, `dayMonthYear(en_US).uppercase(en_US) == "OCT 8, 2026"`, `time(en_US) == "9:00\u202FPM"`; `2026-08-03T19:05:00+02:00`: `numericDate(fr) == "03/08/2026"`, `numericDate(en_US) == "08/03/2026"`, `time(en_US) == "7:05\u202FPM"`; `2026-07-11T22:40` Paris: `shortNumericDate(fr) == "11/07/26"`, `shortNumericDate(en_US) == "07/11/26"`; `2026-11-22T16:05:00+01:00`: `shortWeekday(fr).uppercase(fr) == "DIM"`, `shortWeekday(en_US).uppercase(en_US) == "SUN"`. **Review Focus 5** `regionlessLocalesFormat`: every function with `Locale("fr")` and `Locale("en")` returns a non-blank string.
  - `ObjectPeopleTest` (iOS `namesAndOrder`, `unnamedSoulSkipped`): a snapshot with souls Ana, Elio: `line(snapshot, soulNames = mapOf(ana to "Anaïs"), order = listOf(elio, ana), en, 3)`: `line.named == listOf(elio, ana)`, `names[ana] == "Anaïs"`, `names[elio] == "Elio"`; souls named `"Ana", "", "Nour"`: named names `["Ana", "Nour"]`. Robolectric: `ObjectPeopleLine` has the same height at font scale 1 and 2 for 2 and 8 souls.
  - `ObjectSpeechTest` (Robolectric `qualifiers = "en"`, `dateLocale = Locale.UK`, zone `Europe/Paris`, date Sunday 12 July 2026 22:40, model name `"Instant print"`, souls from `["Ana","Elio","Nour","Mara","Bruno","Ines","Yann","Lou"]`, emotion slug `test-joy` named `Joy`), iOS `ObjectSpeechTests` verbatim:
    - `"Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy."`
    - untitled: `"Instant print. Joy. Sunday, 12 July 2026, 22:40. With Ana, Elio."`; name `""` and no emotion: `"Instant print. Untitled. Sunday, 12 July 2026, 22:40. With Ana, Elio."`
    - eight souls: `"Instant print. Le toit. Sunday, 12 July 2026, 22:40. With Ana, Elio & six others. Joy."`
    - no souls: `"Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy."`, contains no "With".
    - excerpt `"The rails hummed all the way…"`, name `"Le toit!"`: not carried → `"Instant print. Le toit! Sunday, 12 July 2026, 22:40. With Ana, Elio. Joy."`; carried → that + `" The rails hummed all the way…"`.
    - French (`qualifiers = "fr"`, `dateLocale = Locale.FRANCE`, 8 souls): contains `"dimanche 12 juillet 2026 à 22:40."` and `"Avec Ana, Elio & six autres."`.
    - page name wins: `soulNames = {ana: "Anaïs"}` → `"… With Anaïs, Elio. Joy."`; reversed order → `"… With Elio, Ana. Joy."`; souls `"Ana", " ", "Nour"` → `"… With Ana, Nour. Joy."`.
    - colon: name `"Le toit:"`, no souls → `"Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy."`; name `"Le toit,"` starts `"Instant print. Le toit. Sunday"`.
    - blank title `"  \n "` → `"Instant print. Joy. Sunday, 12 July 2026, 22:40. With Ana, Elio."`; `" Le toit  "` no souls → `"Instant print. Le toit. Sunday, 12 July 2026, 22:40. Joy."`.
    - `closed("Le toit :") == "Le toit."`, `closed("Le toit ;") == "Le toit."`, `closed("Le toit") == "Le toit."`, `closed("Le toit!") == "Le toit!"`.
    - memo: same input twice returns the same string; a renamed soul gives another; after `MEMO_LIMIT + 2` distinct labels `memoCount <= MEMO_LIMIT`.
    - emotion `calm`, no souls: en ends `" Calm."`; fr ends `" Calme."`.
    (Date strings follow the Global Constraints' ICU rule.)
  - `ObjectPhotoTest` (Robolectric NATIVE): with an override returning a 10×10 bitmap, the photo draws it (a pixel of the bitmap's colour at the centre); **Review Focus 3** `photoWithoutSigningDrawsTheBed`: no override and no `LocalSnapURLCache` → composes, the bed fills the box, no exception, and a second recomposition does not log again (assert through a `Log` shadow: one `"objects"` warning at most).
- [ ] **Step 2: Run, expect failure. Step 3: Implement.** `ObjectPhoto` silver: `ColorMatrix` saturation 0, contrast 1.06, brightness +0.02 as a `ColorFilter.colorMatrix`, then `ObjectMaterials.SEPIA` at 0.13 drawn over with `BlendMode.Multiply` (iOS `ObjectPhoto.printed`). Signing failures log once per path.
- [ ] **Step 4: Run, PASS; gates.**
- [ ] **Step 5: Commit** `feat(android): the words, dates, people, speech, photo and shadows of moment objects` (+ Co-Authored-By).

### Task 9: The pebble's forms (ink stamp, postmark, laid stone, landing)

**Files:**
- Create in `features/path/objects/forms/`: `PebbleMarkGeometry.kt`, `PebbleMarkLanding.kt`, `PebbleInkStamp.kt`, `PebblePostmark.kt`, `LaidStone.kt`
- Modify: `app/src/debug/kotlin/app/pbbls/android/ObjectLabContent.kt` (a "Forms" section), `MomentObjectScreenshots.kt` (forms previews), `apps/android/CLAUDE.md` (one divergence row)
- Test: `features/path/objects/forms/PebbleMarkLandingTest.kt`, `PebbleMarkGeometryTest.kt`, `PebblePostmarkTest.kt`

**Interfaces:**
- Consumes: `rememberSealPrint`/`drawSeal`/`SealPrint` (`core/ui/render/stone/StoneSeal.kt`, the relief / line / engraving recipes by polarity), `LitStone` (`core/ui/render/stone/LitStone.kt`, `rings = 0f`), `PebbleOutlineGeometry.aspectRatio`, `RingFits`, `PostmarkNoise` (`features/path/card/logic/`), `CardLayout.POSTMARK_DIAMETER`, `ObjectDates`.
- Produces:
  ```kotlin
  object PebbleMarkGeometry { fun frame(width: Dp, valence: Valence): DpSize }   // height = width / PebbleOutlineGeometry.aspectRatio(valence.sizeGroup)
  object PebbleMarkLanding {
      const val PRESS_AT = 0.6f
      fun opacity(progress: Float): Float   // x = clamp(progress / 0.35, 0, 1); 1 − (1 − x)²
      fun scale(progress: Float): Float     // ≤0 → 1.6; ≥1 → 1; ≤ PRESS_AT: 0.96 + 0.64 × (1 − p / 0.6)²; else 0.96 + 0.04 × smoothstep((p − 0.6) / 0.4)
  }
  /** A model's pebble mark: landing as [landing] says when [sealed]; unsealed, an empty box of [room] so the mark later lands in place. */
  @Composable fun PebbleMark(sealed: Boolean, room: DpSize, landing: Float, modifier: Modifier = Modifier, content: @Composable () -> Unit)
  @Composable fun PebbleInkStamp(valence: Valence, glyph: PebbleGlyph?, palette: EmotionPalette?, paper: Color, seed: Long, width: Dp, modifier: Modifier = Modifier)
  @Composable fun PebblePostmark(valence: Valence, glyph: PebbleGlyph?, palette: EmotionPalette?, paper: Color, seed: Long, emotionName: String, at: Instant, diameter: Dp, modifier: Modifier = Modifier)
  object PebblePostmarkText {
      fun stamp(at: Instant, zone: ZoneId, locale: Locale): Pair<String, String>   // (shortNumericDate, time)
      fun ring(name: String, locale: Locale): List<String>                          // the ring's run, memoised per (name, language), at most 32 kept
      val ringMemoCount: Int
  }
  /** The real stone on an object: LitStone with rings = 0, its own shadow, never pinned; always laid left to right. */
  @Composable fun LaidStone(valence: Valence, glyph: PebbleGlyph?, palette: EmotionPalette?, seed: Long, width: Dp, modifier: Modifier = Modifier)
  ```
  Decisions taken here (spec "Left to the builder"): the stamp's silhouette and recipes are Android's existing `StoneSeal` print (`rememberSealPrint(valence, palette, glyph, knockout = paper)`), the knockout being the object's paper colour rather than a `DstIn` cut (HWUI rule); its wear is `PostmarkNoise` laid as paper-coloured speckles over the ink, as `DomainPostmark` does, and the stamp is drawn with `BlendMode.Multiply`. The postmark is built from iOS `PebblePostmark.swift`'s measures (stamp 0.36 × 0.34 of the diameter centred at 0.40, band 0.605–0.735, date 6.4 at 72, tilt −8°) and reuses `RingFits` and `PostmarkNoise`; `DomainPostmark` is not changed. A `PebbleInkStamp` with `glyph = null` keeps silhouette, colour and side. `LaidStone` wraps `LitStone(…, press = remember { StonePressState() }, width = width, rings = 0f)` in `CompositionLocalProvider(LocalLayoutDirection provides Ltr)`.

- [ ] **Step 1: Write the failing tests.**
  - `PebbleMarkLandingTest`, iOS verbatim: `opacity(0) == 0`, `opacity(1) == 1`, `scale(0) == 1.6`, `scale(1) == 1`; `scale(PRESS_AT) == 0.96` and it is the minimum over the grid 0, 0.01, …, 1; opacity non-decreasing over the grid; `opacity(0.35) == 1`; `opacity(-1) == 0`, `scale(-1) == 1.6`, `opacity(2) == 1`, `scale(2) == 1` (tolerance 1e-6).
  - `PebbleMarkGeometryTest`: for every `Valence.entries`: `frame(60.dp, v).width == 60.dp` and `width / height == PebbleOutlineGeometry.aspectRatio(v.sizeGroup)` within 0.001.
  - `PebblePostmarkTest` (Robolectric): Paris, Saturday 11 July 2026 22:40: `stamp(·, Paris, Locale.US) == ("07/11/26", time starting "10:40" and containing "PM")`; `stamp(·, Paris, Locale.FRANCE) == ("11/07/26", "22:40")`; ring memo: `ring("Joyful", en)` twice → equal, `ringMemoCount` unchanged by the second call, `1 ≤ ringMemoCount ≤ 32`; `ring("", en)` holds only separators (no letter).
- [ ] **Step 2: Run, expect failure. Step 3: Implement.**
- [ ] **Step 4: Lab and previews.** The lab's "Forms" section and a `@PreviewTest ObjectForms` (paper, night) draw, on a paper swatch filled with `ObjectMaterials.hex(0xF4EFE6)`: the stamp for the three polarities × small/medium/large at 60 dp; stamp and postmark with `glyph = null`; the postmark for the three polarities at 80 dp; the laid stone for the three polarities at 70 dp on a kraft swatch with its grain.
- [ ] **Step 5: CLAUDE.md row.** In `apps/android/CLAUDE.md`'s divergence table: `| The moment objects (card models) are hand-drawn in Compose, not stock Material 3, as the magnéto is; controls around them stay stock | #1744 |`.
- [ ] **Step 6: Run, PASS; gates.**
- [ ] **Step 7: Commit** `feat(android): the pebble's ink stamp, postmark and laid stone for moment objects` (+ Co-Authored-By).

---

## Every model task (Tasks 10, 11, 13, 15, 17): the drawing checklist

Each model drawing task does all of the following; its own section lists only what differs.

1. **Read the iOS files named** in the task, whole. Port every measure value for value in object units: `val u = width / 100` (a `Dp`), every iOS `x * u` stays `x * u`. Colours: the model's palette `core/designsystem/objects/<Model>Palette.kt` (port of iOS `<Model>Palette.swift`, each material through `ObjectMaterials.hex` and `.dimmed(night)`), inks and chrome as the iOS model names them (`Color.pebbles.onSurface` → `MaterialTheme.colorScheme.onSurface`, etc.), the pebble's colour from `StonePalette` (`StoneTones.spot/deep`, `BLANK_STONE_PALETTE` when `!hasPebble`).
2. **Signature:** `internal object <Model>Object : MomentObject` with `override val spec = MomentObjects.<MODEL>`, `override fun aspect(snapshot)` delegating to the layout object, `@Composable override fun Draw(snapshot, width, context, modifier)`. The root is `ObjectFrame { Box(modifier.size(width, width / aspect(snapshot)).objectImage(label).objectRaster(room)) { … } }`.
3. **Caching:** each still part draws in `Modifier.drawWithCache { … onDrawBehind { … } }` whose cache keys are only the snapshot, the width and `night` (paths, shaders, `BlurMaskFilter` paints built in the cache block, never in `onDraw`); grain through `drawObjectGrain`; text through `Text` with `ObjectType` styles. Nothing animates at rest (no `animate*`, no transition, no `withFrameNanos`); the only motion is `PebbleMark`'s landing, driven by `context.markLanding`.
4. **The mark:** through `PebbleMark(sealed = snapshot.hasPebble, room = <the form's size>, landing = context.markLanding)`, so an unsealed object keeps the sealed one's layout.
5. **TalkBack:** `label = ObjectSpeech.label(stringResource(spec.displayName), snapshot, names from context.soulsById, context.soulOrder, LocalResources.current, locale, carries = <true when the model prints the excerpt>, namedInFull = <the model's own count>)`.
6. **RTL:** as iOS: printed markings pinned left to right (`CompositionLocalProvider(LocalLayoutDirection provides Ltr)` around them), app text follows the layout direction, physical parts mirror where the iOS model mirrors them.
7. **Register** the model in `MomentObjectDrawings.all`; the lab shows it with no other change.
8. **Previews** in `MomentObjectScreenshots.kt`: one `@PreviewTest` per fixture group listed in the task, each annotated paper, night (`uiMode = UI_MODE_NIGHT_YES`), `@PreviewFrench`, `@PreviewLargeFont`, drawn at a Path width and the opened width through the file's `ObjectPreview` helper. At most 8 per model (ledger ruling).
9. **UI test** `<Model>ObjectUiTest` (Robolectric NATIVE): `assertObjectStable(<Model>Object, <fixture>)` for each fixture in the task (Review Focus 4), and `the label is the model's sentence` (content description equals `ObjectSpeech.label(...)` for one fixture).
10. **Gates**, then commit with the task's message.

### Task 10 (part 4, `feat/1744-android-objects-instant`): `instant`

**Files:** Create `features/path/objects/instant/InstantLayout.kt`, `InstantObject.kt`, `core/designsystem/objects/InstantPalette.kt`; modify `MomentObjectDrawings.kt`, `MomentObjectScreenshots.kt`, `res/values*/strings.xml` only if the iOS model prints a catalogue string. Test: `features/path/objects/instant/InstantObjectTest.kt`, `InstantObjectUiTest.kt`.
**iOS reference:** `Instant/InstantObject.swift`, `InstantLayout.swift`, `InstantPalette.swift`.

**Interfaces:**
- Produces: `object InstantLayout { const val BORDER = 6f; const val WINDOW = 88f; const val MARGIN = 27f; const val NAMED_IN_FULL = 4; fun aspect(ratio: Float?): Float /* 100 / (BORDER + WINDOW / clampedRatio(ratio) + MARGIN) */; fun windowHeight(ratio: Float?): Float; fun dateLine(at: Instant, zone: ZoneId, locale: Locale): String /* stampDate + " · " + time */ }` (+ the remaining iOS constants: `TEXT_TOP 2.6`, `TEXT_TRAILING 20`, `STAMP_WIDTH 14`, `STAMP_INSET 2`, `TITLE 8.5`, `DATE 3.7`, `NAMES 3.1`, `NAMES_TRACKING 0.13`, `MARK 5`); `internal object InstantObject : MomentObject`.

- [ ] **Step 1: Failing tests**, iOS `InstantObjectTests` verbatim: `needs a photo and nothing else` (`spec.needs == MomentObjectNeeds(REQUIRED, false, false)`, slug `"instant"`, unmet by `noPhotoWords`/`noPhotoVoice`, met by `photo(SQUARE)`); `grains == setOf(PAPER)`; aspect `(1) == 100/121`, `(1.5) == 100/(33 + 88/1.5)`, `(2/3) == 100/165` (±5e-4), `aspect(photo(LANDSCAPE)) == InstantLayout.aspect(1.5f)`; `aspect(4) == aspect(2)`, `aspect(0.2) == aspect(0.5)`, `aspect(null) == aspect(1)`; `resolve("instant", noPhotoWords) == TELEGRAM`, `resolve("instant", photo(PORTRAIT)) == INSTANT`; registered in `MomentObjectDrawings`; `dateLine(2026-07-11T22:40+02:00, Paris, fr) == "sam. 11 juil. 2026 · 22:40"`. UI fixtures: the three photos, `longest`, `emojiTitle`, `noGlyph`, `photo(SQUARE, pebble = false)`.
- [ ] **Steps 2–4:** fail, implement per the checklist (people `NAMED_IN_FULL` 4, the ink stamp in the margin's trailing corner, title in Caveat, date in mono, paper grain), pass. Previews: `InstantPhotos` (three ratios), `InstantEdgeCases` (`longest`, `emojiTitle`, `noGlyph`, unsealed square).
- [ ] **Step 5: Commit** `feat(android): the instant print model` (+ Co-Authored-By).

### Task 11 (part 5, `feat/1744-android-objects-old-print`): `old-print`

**Files:** Create `features/path/objects/oldprint/OldPrintLayout.kt`, `OldPrintObject.kt`, `core/designsystem/objects/OldPrintPalette.kt`; modify `MomentObjectDrawings.kt`, `MomentObjectScreenshots.kt`. Test: `features/path/objects/oldprint/OldPrintObjectTest.kt`, `OldPrintObjectUiTest.kt`.
**iOS reference:** `OldPrint/OldPrintObject.swift`, `OldPrintLayout.swift`, `OldPrintPalette.swift`.

**Interfaces:**
- Produces: `object OldPrintLayout { /* every iOS constant: BORDER 3.2, FRAME 1.5, FOOT 4.4, PHOTO = 100 − 2 × (BORDER + FRAME), MARGIN 17, PAPER_CORNER 0.35, FRAME_CORNER 0.6, PHOTO_CORNER 0.7, EDGE 2.4, EDGE_INSET 2.6, TEXT_SIDE 0.8, STAMP_GAP 3, STAMP_WIDTH 13, TITLE 3.6, NAMES 2.8, NAMES_TRACKING 0.13, MARK 3.6, EMOTION 3 */ const val NAMED_IN_FULL = 4; fun aspect(ratio: Float?): Float; data class Edge(val leading: String, val centre: String, val trailing: String); fun edge(at: Instant, zone: ZoneId, locale: Locale): Edge /* ("▸ $day", numericDate + " · " + time, "${day}A") */ }`; `internal object OldPrintObject : MomentObject` (photo through `ObjectPhoto(look = SILVER)`).

- [ ] **Step 1: Failing tests**, iOS `OldPrintObjectTests` verbatim: needs (`REQUIRED,false,false`, slug `"old-print"`, unmet by words/voice, met by square); `grains == setOf(PAPER)`; aspect `(1) == 100/116.7`, `(1.5) == 100/86.5`, `(2/3) == 100/162` (±5e-4), `aspect(photo(LANDSCAPE))` delegates; clamps `(4)==(2)`, `(0.2)==(0.5)`, `(null)==(1)`; edge at `2026-08-03T19:05+02:00` Paris: fr `("▸ 3", "03/08/2026 · 19:05", "3A")`, en_US `("▸ 3", "08/03/2026 · 7:05\u202FPM", "3A")`; `resolve("old-print", noPhotoWords) == TELEGRAM`, `resolve("old-print", photo(PORTRAIT)) == OLD_PRINT`. UI fixtures: three photos, `longest`, `noGlyph`, unsealed portrait.
- [ ] **Steps 2–4** per the checklist (the film edge pinned LTR). Previews: `OldPrintPhotos`, `OldPrintEdgeCases`.
- [ ] **Step 5: Commit** `feat(android): the old print model` (+ Co-Authored-By).

### Task 12 (part 6, `feat/1744-android-objects-tag`): the tag's assembly and string

**Files:** Create `features/path/objects/tag/TagAssembly.kt`, `TagString.kt`. Test: `features/path/objects/tag/TagAssemblyTest.kt`.
**iOS reference:** `Tag/TagAssembly.swift`, `Tag/TagString.swift` (pure geometry; no drawing in this task).

**Interfaces:**
- Produces (iOS names, Kotlin types, object units, `Rect`/`Offset`/`Size` from `androidx.compose.ui.geometry`):
  ```kotlin
  object TagAssembly {
      // every iOS constant, value for value: TAG_SHAPE 1.57, LOOP_RISE 22, PHOTO_BOX (71 × 66), BORDER 2.4, PRINT_ORIGIN (6, 6),
      // ASSEMBLED_TAG_WIDTH 52, ASSEMBLED_TAG_X 43, TAG_OVERLAP 16, TAG_HIGHEST 30, PRINT_TILT −1.5, TAG_TILT 4, SHOULDER_INSET 0.25,
      // SHOULDER_DROP 0.11, EYELET_TOP 10, RING 17, EYELET 9, STONE_WIDTH 44, STONE_HEIGHT 44, STONE_TOP 20, TEXT_TOP 68,
      // TEXT_LEADING 8.5, TEXT_TRAILING 7.4, TEXT_BOTTOM 6.8, STAMP 4.9, TITLE 13, NAMES 4.8, NAMES_TRACKING 0.13, MARK 6,
      // EXCERPT 6.8, EMOTION 4.8, EMOTION_TRACKING 0.3, STAMP_TILT −2.2, STRING 1.5, TWIST 0.7, TWIST_GAP 1.3, NAMED_IN_FULL 3
      data class Layout(val size: Size, val tag: Rect, val print: Rect?, val loop: Boolean) { val mirrored: Layout }
      fun layout(ratio: Float?): Layout              // ratio null = no photo
      fun aspect(ratio: Float?, hasPhoto: Boolean): Float
      fun eyeletCentre(layout: Layout, tilt: Float): Offset
      fun overhang(layout: Layout): ObjectInsets
      fun corners(rect: Rect): List<Offset>
      fun rotate(point: Offset, about: Offset, degrees: Float): Offset
  }
  data class TagTurn(val start: Offset, val end: Offset, val reach: Offset)
  data class TagBand(val start: Offset, val end: Offset)
  data class TagStringGeometry(
      val turns: List<TagTurn>, val bands: List<TagBand>, val knotOnPrint: Offset, val leadEnd: Offset,
      val lead: Path, val under: Path, val over: Path, val knot: Path,
      val leadPoints: List<Offset>,                  // the lead's on-curve points as drawn, object units
      val loopStart: Offset, val loopEnd: Offset, val loopApex: Offset,
  )
  object TagString { fun geometry(layout: TagAssembly.Layout, mirrored: Boolean): TagStringGeometry }
  ```
  Coordinates follow iOS exactly (turn and band x in the print's own frame, the lead and the eyelet in the object's).
- [ ] **Step 1: Failing tests**, iOS `TagAssemblyTests` verbatim (tolerance 0.05 unless stated): no photo: `size == Size(100, 179)`, `loop`, `print == null`, `tag == Rect(0, 22, 100, 179)` (left, top, right, bottom), `TagAssembly.aspect(null-photo) == 100/179` (±5e-4); landscape 1.5: print at (6, 6), 75.8 × 52.13, `tag.top == 42.13`, `tag.left == 43`, `tag.width == 52`, `size.height == 123.77`, `!loop`; portrait 2/3: print inner (minus 2 × `BORDER`) 44 × 66, `tag.top == 60.8`; bounds: for ratio 0.5, 0.6 … 2.0 and null: tag and print inside the frame; every corner turned by its tilt (and mirrored, sign flipped) inside the frame grown by `TagObject.room(layout, u = 3)` — **this one test moves to Task 13**, where `room` exists; overhang `top, leading, bottom < 2`, `leading == trailing`; clamps: `aspect(4, true) == aspect(2, true)`, `aspect(0.2, true) == aspect(0.5, true)`, `aspect(null, true) == aspect(1, true)`, `aspect(1.5, false) == 100/179`; the string fastens for ratios 0.5, 2/3, 1, 1.5, 2: two turns, each reaching past one side of the print (`reach.x < 0 || reach.x > print.width`), one each side, each start and end strictly inside `0 < x < print.width`; two bands each crossing the face (`start.x <= 0 && end.x >= print.width`); `knotOnPrint` strictly inside the print; `leadEnd == eyeletCentre(layout, TAG_TILT)` (±0.001); `lead, under, over, knot` non-empty; `leadPoints` contains a point within 0.001 of the eyelet centre and its last point lies within `RING / 2 × tag.width / 100` of it; the lone tag: no turns, bands or lead; `loopStart` and `loopEnd` within `EYELET / 2` of `eyeletCentre(lone, 0)`; `0 < loopApex.y < lone.tag.top`; `over` and `knot` non-empty; mirrored 1.5: `print.right == 94`, `tag.left == 5`, `geometry(mirror, true).leadEnd == eyeletCentre(mirror, −TAG_TILT)` (±0.001).
- [ ] **Steps 2–4:** fail, implement, pass; gates.
- [ ] **Step 5: Commit** `feat(android): the tag's assembly and its string` (+ Co-Authored-By).

### Task 13 (part 6): `tag` drawn

**Files:** Create `features/path/objects/tag/TagObject.kt`, `TagCard.kt`, `core/designsystem/objects/TagPalette.kt`; modify `MomentObjectDrawings.kt`, `MomentObjectScreenshots.kt`. Test: `features/path/objects/tag/TagObjectTest.kt`, `TagObjectUiTest.kt`.
**iOS reference:** `Tag/TagObject.swift`, `Tag/TagCard.swift`, `Tag/TagPalette.swift` (and Task 12's files).

**Interfaces:**
- Consumes: Task 12; `LaidStone` (the drawn stone on the tag, no rings), `ObjectPhoto(look = COLOUR)`, `drawObjectGrain(KRAFT/FIBRE/PAPER)`.
- Produces: `internal object TagObject : MomentObject { fun room(layout: TagAssembly.Layout, u: Float): ObjectInsets; fun stamp(at: Instant, zone: ZoneId, locale: Locale): Pair<String, String> /* (dayMonthYear.uppercase(locale), time.uppercase(locale)) */ }`.
- [ ] **Step 1: Failing tests:** needs (`EITHER,false,false`, slug `"tag"`, met by words, voice and square; `resolve("tag", noPhotoWords) == TAG`); `grains == setOf(KRAFT, FIBRE, PAPER)`; `aspect(photo(LANDSCAPE)) == TagAssembly.aspect(1.5f, true)`; the moved bounds test (corners inside the room, ratios 0.5…2.0 and null, both directions); stamp at `2026-10-08T21:00+02:00` Paris: fr `("8 OCT. 2026", "21:00")`, en_US `("OCT 8, 2026", "9:00\u202FPM")`. UI fixtures: `noPhotoWords`, `noPhotoVoice`, the three photos, `longest(null)`, `noPhotoWords(pebble = false)`.
- [ ] **Steps 2–4** per the checklist (the print and the tag tied by the string, the photo once in the print, the string's under/over draw order as iOS, the stone laid on the tag, tilts from `TagAssembly`). Previews: `TagAlone`, `TagWithPhotos`, `TagEdgeCases`.
- [ ] **Step 5: Commit** `feat(android): the tag model` (+ Co-Authored-By).

### Task 14 (part 7, `feat/1744-android-objects-telegram`): the telegram's strips

**Files:** Create `features/path/objects/telegram/TelegramStrips.kt`. Test: `features/path/objects/telegram/TelegramStripsTest.kt`.
**iOS reference:** `Telegram/TelegramStrips.swift`.

**Interfaces:**
- Produces: `object TelegramStrips { fun message(name: String?, excerpt: String?, locale: Locale): String; fun lines(message: String, widths: List<Float>, measure: (String) -> Float): List<String>; fun wordCount(excerpt: String?): Int }`. Graphemes through `java.text.BreakIterator.getCharacterInstance(locale)` (extended grapheme clusters on JDK 21 and on ART), never `Char` indexing; uppercase with `uppercase(locale)`.
- [ ] **Step 1: Failing tests**, iOS `TelegramStripsTests` verbatim, measure = one per grapheme (`{ s -> graphemeCount(s).toFloat() }`), `fr = Locale.FRANCE`, `en = Locale.US`:
  - `message("Il a dit oui", "Rendez-vous dimanche. Ça stop!", fr) == "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP"`
  - `message("été", "garçon", fr) == "ÉTÉ STOP GARÇON"`
  - `message("  Une nuit sans sommeil ", null, fr)` and `message("Une nuit sans sommeil.", "", fr)` == `"UNE NUIT SANS SOMMEIL STOP"`
  - `message(null, "Still awake. Counted   breaths", en) == "STILL AWAKE STOP COUNTED BREATHS"`; `message(" ", "Still awake.", en) == "STILL AWAKE STOP"`
  - `message("She said yes!", "Lunch on Sunday.", en) == "SHE SAID YES STOP LUNCH ON SUNDAY STOP"`
  - `message("Night", "Three twelve and still the eyes", en) == "NIGHT STOP THREE TWELVE AND STILL THE EYES"`
  - `message(null, "And then…", en) == "AND THEN STOP"`; `message(null, "And then... nothing", en) == "AND THEN STOP NOTHING"`; `message(null, "Quoi ?! Non", fr) == "QUOI STOP NON"`
  - `message("Mum’s place", "Rendez-vous at 3.5 km 🎉. Yes", en) == "MUM’S PLACE STOP RENDEZ-VOUS AT 3.5 KM 🎉 STOP YES"`; `message("l'été", null, fr) == "L'ÉTÉ STOP"`
  - `message(null, "(etc.), ok", en) == "(ETC.), OK"`; `message(null, "The U.S.'s flag", en) == "THE U.S.'S FLAG"`; `message(null, "Il a dit «oui.» Puis", fr) == "IL A DIT «OUI» STOP PUIS"`
  - `message(null, "Dr. Martin est venu.", fr) == "DR STOP MARTIN EST VENU STOP"`; `message("Straße", null, Locale.GERMANY) == "STRASSE STOP"`; `message(null, "Fini.🎉 Bravo", fr) == "FINI.🎉 BRAVO"`; `message(null, "Fini. 🎉 Bravo", fr) == "FINI STOP 🎉 BRAVO"`
  - `message("לילה בלי שינה", "עדיין ער. ספרתי נשימות", en) == "לילה בלי שינה STOP עדיין ער STOP ספרתי נשימות"`; `message(null, "هل أنت مستيقظ؟ نعم", en) == "هل أنت مستيقظ STOP نعم"`
  - empty: `message(null, null, en)` and `message("  ", "\n", en)` are `""`; `lines("", [20, 20])` and `lines("A B", [])` are empty
  - `lines("IL A DIT OUI STOP RENDEZ-VOUS", [12,12,12,12]) == ["IL A DIT OUI", "STOP", "RENDEZ-VOUS"]`
  - sixty `"WORD${i % 10}"` joined by spaces (≥ 300 chars), widths `[20, 20, 14, 14]`: four lines, each within its width, the last ends with "…"
  - a 160-letter word `A…Z` cycled, widths `[20,20,14,14]`: line lengths `[20,20,14,14]`, last ends "…", the joined lines without "…" are a prefix of the word of 67 letters
  - `lines("AB CDEFGHIJKL M", [6,6,6]) == ["AB", "CDEFGH", "IJKL M"]`
  - 30 × `"👨‍👩‍👧‍👦"`, widths `[8,8,5,5]`: four lines, every grapheme the family or "…", last ends "…"
  - `lines("ABC DEF", [1]) == ["…"]`; `lines("ABCD EFGH", [4,4]) == ["ABCD", "EFGH"]`; `lines("AB CD EF GHIJ", [8,4]) == ["AB CD EF", "GHIJ"]`
  - `lines(family, [0.5, 5]) == [family]`; `lines(family + " AB", [0.5, 5]) == [family, "AB"]`
  - `wordCount("Il a dit oui. Rendez-vous") == 5`; `wordCount(null) == 0`; `wordCount("  one\ttwo\nthree  ") == 3`
- [ ] **Steps 2–4:** fail, implement, pass; gates.
- [ ] **Step 5: Commit** `feat(android): the telegram's message and strips` (+ Co-Authored-By).

### Task 15 (part 7): `telegram` drawn

**Files:** Create `features/path/objects/telegram/TelegramObject.kt`, `core/designsystem/objects/TelegramPalette.kt`; modify `MomentObjectDrawings.kt`, `MomentObjectScreenshots.kt`, `res/values/strings.xml`, `res/values-fr/strings.xml`. Test: `features/path/objects/telegram/TelegramObjectTest.kt`, `TelegramObjectUiTest.kt`.
**iOS reference:** `Telegram/TelegramObject.swift`, `Telegram/TelegramPalette.swift`.

**Interfaces:**
- Consumes: Task 14; `PebblePostmark`; `drawObjectGrain(FIBRE)`.
- Produces: `internal object TelegramObject : MomentObject { const val FORM_ASPECT = 1.36f; const val NAMED_IN_FULL = 3 }`; strings `path_objects_telegram_header` Telegram / Télégramme, `path_objects_telegram_words` Words / Mots, `path_objects_telegram_filed_on` Filed on / Déposé le, `path_objects_telegram_at` At / À, `path_objects_telegram_to` To / Destinataire.
- [ ] **Step 1: Failing tests:** slug `"telegram"`, needs `(FORBIDDEN, true, false)`, met by `noPhotoWords`, not by `noPhotoVoice`, `longest` or `photo(SQUARE)`; `resolve("telegram", noPhotoWords) == TELEGRAM`; `grains == setOf(FIBRE)`; `aspect(noPhotoWords) == aspect(longest(null)) == 1.36`; the five printed words in en and fr (Robolectric `qualifiers`), and `header` uppercased in fr is `"TÉLÉGRAMME"`; the display name in fr is `"Télégramme"`. UI fixtures: `noPhotoWords`, `longest(null)`, `words(1, "Il a dit oui", "Rendez-vous dimanche. Ça stop!", souls = 3)`, `noPhotoWords(pebble = false)`. The strips are measured with the TextMeasurer of the strip's `ObjectType` style; the excerpt is carried (`carries = true`).
- [ ] **Steps 2–4** per the checklist (the form's printed words in the app's language and direction, the message in strips of tape, the postmark as the pebble). Previews: `TelegramForms`, `TelegramEdgeCases`.
- [ ] **Step 5: Commit** `feat(android): the telegram model` (+ Co-Authored-By).

### Task 16 (part 8, `feat/1744-android-objects-cassette`): the cassette's layout and shell

**Files:** Create `features/path/objects/cassette/CassetteLayout.kt`, `CassetteShell.kt`. Test: `features/path/objects/cassette/CassetteLayoutTest.kt`.
**iOS reference:** `Cassette/CassetteLayout.swift`, `Cassette/CassetteShell.swift`.

**Interfaces:**
- Produces: `object CassetteLayout { const val ASPECT = 1.58f; const val NAMED_IN_FULL = 3; val DARK_INK_LUMINANCE: Float; val LIGHT_INK_LUMINANCE: Float /* the light scheme's onSurface and onPrimary, as iOS resolves the day's roles */; fun luminance(red: Float, green: Float, blue: Float): Float; fun contrast(a: Float, b: Float): Float; fun bandTakesDarkInk(luminance: Float): Boolean; fun dateLine(at: Instant, zone: ZoneId, locale: Locale): String /* "${shortWeekday.uppercase} ${numericDate} · ${time.uppercase}" */ /* + every iOS measure */ }`; `object CassetteShell { data class Foot(val base: Float, val top: Float, val height: Float); fun foot(rect: Rect): Foot; fun shellPath(rect: Rect): Path; fun footPath(rect: Rect): Path }`.
- [ ] **Step 1: Failing tests**, iOS `CassetteObjectTests` verbatim: the shell at `Rect(0, 0, 100, 100 / 1.58)`: `foot == Foot(60, 46, 13)`, `shellPath` bounds 100 × rect height (±0.01), `footPath` bounds width 60, top `rect.height − 13` (±0.01); band ink: `DARK_INK_LUMINANCE < 0.05`, `LIGHT_INK_LUMINANCE > 0.8`; for band 0, 0.05 … 1: the picked ink's `contrast` ≥ the other's; `contrast(1, 0) == 21` (±1e-4); `bandTakesDarkInk(0.05) == false`, `(0.15) == false`, `(0.3) == true`, `(0.8) == true`; `luminance(1,1,1) == 1`, `luminance(0,0,0) == 0`; berry `#8E4955` takes the light ink; dateLine at `2026-11-22T16:05+01:00` Paris: fr `"DIM 22/11/2026 · 16:05"`, en_US `"SUN 11/22/2026 · 4:05\u202FPM"`.
- [ ] **Steps 2–4:** fail, implement, pass; gates.
- [ ] **Step 5: Commit** `feat(android): the cassette's layout and shell` (+ Co-Authored-By).

### Task 17 (part 8): `cassette` drawn, and every model registered

**Files:** Create `features/path/objects/cassette/CassetteObject.kt`, `CassetteBody.kt`, `CassetteWindow.kt`, `core/designsystem/objects/CassettePalette.kt`; modify `MomentObjectDrawings.kt`, `MomentObjectScreenshots.kt`. Test: `features/path/objects/cassette/CassetteObjectTest.kt`, `CassetteObjectUiTest.kt`, `features/path/objects/MomentObjectRegistryTest.kt`.
**iOS reference:** `Cassette/CassetteObject.swift`, `CassetteBody.swift`, `CassetteWindow.swift`, `CassettePalette.swift`.

**Interfaces:**
- Produces: `internal object CassetteObject : MomentObject { fun stampEmotion(snapshot: MomentObjectSnapshot, resources: Resources, locale: Locale): String? /* null when untitled: the title is already the emotion */ }`.
- [ ] **Step 1: Failing tests:**
  - `CassetteObjectTest`: needs `(FORBIDDEN, false, true)`, slug `"cassette"`, met by `noPhotoVoice` and `voice(1, "Call", souls = 3)`, not by `voice(2, "Call", photo = SQUARE)`, `noPhotoWords`, `photo(LANDSCAPE)`; `grains == setOf(PLASTIC, PAPER)`; untitled `voice(6, "  ", souls = 1)`: `ObjectWords.title == ` its emotion's name and `stampEmotion == null`; titled `voice(7, "Call", 1)`: `stampEmotion ==` the emotion's name; `aspect == 1.58` for `noPhotoVoice, noPhotoWords, longest, longest(null), noGlyph, emojiTitle, voice(3, null, 8)` and the three photos; `resolve("cassette", voice(4, "Call", photo = PORTRAIT)) == INSTANT`, `resolve("cassette", noPhotoVoice) == CASSETTE`.
  - `MomentObjectRegistryTest` (closes the stack): `every registered model is drawn` (`MomentObjects.all.all { MomentObjectDrawings.of(it) != null }`); `an unsealed object keeps the sealed one's aspect` (for each drawn model, for each pair of `ObjectFixtures.coverage(true)` and `coverage(false)` whose sealed snapshot meets the needs: `!unsealed.hasPebble` and `aspect(unsealed) == aspect(sealed)`); `every model has its own name` (Robolectric en and fr: the six display names are distinct and non-blank).
  - UI fixtures: `noPhotoVoice`, `voice(3, null, souls = 8)`, `voice(7, "Call", 1)`, `noPhotoVoice(pebble = false)`.
- [ ] **Steps 2–4** per the checklist (shell, label with the title, the band's ink by `bandTakesDarkInk` on the pebble's colour, the label's mark as the pebble, plastic and paper grain; no reel moves). Previews: `CassetteTapes`, `CassetteEdgeCases`.
- [ ] **Step 5: Commit** `feat(android): the cassette model` (+ Co-Authored-By).

---

### Task 18: Stack end — weight, map, submission

**Files:** none in the repo beyond what earlier tasks touched.

- [ ] **Step 1: APK size.** On the stack tip and on its base (`git worktree add` a sibling at the base commit, or `git stash`-free checkout in a second worktree), run `npm run build --workspace=@pbbls/android` and record `stat -f %z apps/android/app/build/outputs/apk/debug/app-debug.apk` for both. Also `(cd apps/android && ./gradlew bundleRelease)` on both (skipped and said so if it needs the upload key) and record `app/build/outputs/bundle/release/app-release.aab` sizes (the debug APK carries the lab; the release figure is what users download). Report both deltas in the top PR's body and in the coordinator's report. Expected: release delta well under 200 KiB (no font, no bitmap added; code only). If it is larger, find the cause before submitting.
- [ ] **Step 2: Arkaik.** Through `arkaik-mcp` only (if the tools are not available, say so and stop this step): create the card-model nodes the spec names (one per model, `metadata.product: app`), and move the Android acceptances/views for the Path objects to `development` (`update_node`). Never `live`. Never edit `docs/arkaik/bundle.json`.
- [ ] **Step 3: Device check (maintainer).** Install the debug build on the Pixel 8, open Object Lab, compare each model with the iOS app's lab on the iPhone 15 (paper, night, French, font 2). Note what differs in the top PR; do not fix in this stack what belongs to stacks 3–4.
- [ ] **Step 4: Submit the stack** with the `gh-stack` skill when the coordinator says so: eight PRs bottom to top, titles from the parts table, each body starting `Resolves #1744` only on the top PR (`Part of #1744` below), key files, `Data safety: no change`, the ICU date differences found (Global Constraints), labels `feat` + `android` (+ `ui`), milestone M64 · New Path. No Kritik finding id, no `## Lab Note`. Never merge.

---

## Self-review notes (for the executor's reviewer)

- Spec coverage, stack 1: reading `skin`/`excerpt` (Task 1), the excerpt (Task 1), resolve and proposal with iOS's tables (Task 3), foreign payloads incl. null, absent, `"postcard"` and every known slug (Task 1), the edit sends no `skin` (Task 1), the contract (Task 4), classic moved onto it with no visible change (Task 5), shared forms (Tasks 7–9), the five models (Tasks 10–17), the lab with photo ratios, words, voice, people, paper and night, font scale 1 and 2 (Task 6), decision log and divergence rows (Tasks 6, 9), APK delta (Task 18). The weight measure of a dense week's scroll belongs to stack 3 (spec: "before stack 3 is called done").
- iOS tests deliberately not ported: `ObjectPeopleTests.inkResolvesAsSwiftUI` (UIKit trait resolution, no Android counterpart); `ObjectTypeTests.monoFaceResolves` (measures the system mono under UIKit; Android asserts the family instead, as Robolectric's font set is not the device's); `ObjectDatesTests` (iOS's environment pinning has no Android counterpart: formats take their locale and zone as parameters); `MomentObjectNamesTests` (the picker's names belong to stack 2).
