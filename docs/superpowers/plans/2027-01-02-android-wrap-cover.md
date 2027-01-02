# The month's cover on Android: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On Android, the month's cover becomes the iPhone's: a ring of real stones in raked sand, wrapped in a band of cotton with the month's most present people embroidered on it.

**Architecture:** As for the stones: `packages/cloth` writes Android's shaders and data, the layout is written again in pure Kotlin and held to golden numbers, and one background thread draws off screen with OpenGL ES 3. Pictures are kept in memory and on disk. The cover is then `MomentStone`s over a picture of sand, with a picture of the band laid over the card, outside its clip.

**Tech Stack:** TypeScript (generator), Kotlin, Compose, Hilt, `EGL14` + `GLES30`, JUnit 4 + Robolectric. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md` (C1, C2, C3, C5, C6's drawing), as changed by `2026-12-30-wrap-cover.md` (D1 to D10, D7 bis) and `2026-12-31-three-stitches.md` (S1 to S8). **Where they differ, the iOS code on main wins.**

**Status:** approved by the maintainer on 2027-01-02, patches in the lab only. Issue #2012. Built on 2027-01-02, all six parts open for review. Two limits are missed (below) and wait for the maintainer's word.

## What users get, and what they do not

| | In this plan |
|---|---|
| The sand disc with its stones | yes, on the cover and on the deck's end card |
| People embroidered on the band, five at most | yes, back stitch for all, as on iPhone |
| A person linked to a connection | embroidered like the others, with the drawing and name the user gave them, as on iPhone |
| Patches | drawn by Android's engine and shown in the lab. **Not on the cover**: no surface has them yet. Their tables, their RPCs and everyone's starting patch are part 4 of the spec, which waits for the maintainer |

## Decisions this plan takes

- **A1. The layout is ported to Kotlin, not run as a script.** iOS runs `cloth.js`. Android has no script engine, and the stones settled this (#1899).
- **A2. The cloth has its own thread and its own GL context.** `StoneEgl` takes the place of any context current on its thread. `StoneEgl`, `StoneGl`, `StoneTextures` and `ProgramStore` are reused, not copied.
- **A3. Names' widths are generated Kotlin, their lines are an asset.** The first frame measures names without reading a file.
- **A4. Pictures are kept as lossless WebP.** Lossy bands the faint sand. If a read misses its 10 ms, stop and show the figures.
- **A5. A fifth permanent local, `LocalClothPictures`**, for the reason the stones have theirs: leaves read it where they draw. It gets its decision log entry and its line in `apps/android/CLAUDE.md`.
- **A6. The sand is drawn for the brand's paper** (`255 255 255`, night `27 27 30`) and laid on `stock` whatever the scheme. It is light and shade with alpha, so it sits on a wallpaper's tint too. Looked at in the lab on both. The cloth never takes the wallpaper's colours: the spec leaves that for later.
- **A7. The card keeps Android's own shell** (`MonthDeckPaper`, its corner and shadow).

## The stack

Milestone M64, labels `feat`, `ui`, `android` (part 1 adds `core`). One new issue: `[Feat] Android: the month's cover in raked sand, with its band`.

| Part | Tasks | Branch | PR title |
|---|---|---|---|
| 1 | 1–3 | `feat/2012-android-cloth-layout` | `feat(android): lay cloth out as the engine does` |
| 2 | 4, 5 | `feat/2012-android-cloth-gl` | `feat(android): draw cloth off screen` |
| 3 | 6, 7 | `feat/2012-android-cloth-pictures` | `feat(android): keep the pictures of the cloth` |
| 4 | 8, 9 | `feat/2012-android-cover-pieces` | `feat(android): lay the month's cover out in the lab` |
| 5 | 10, 11 | `feat/2012-android-cover` | `feat(android): a month's cover in sand and cotton` |
| 6 | 12 | `docs/2012-android-cover` | `docs(android): close the month's cover` |

Users see nothing before part 5. Each merge needs the maintainer's own yes. **Stop after part 2** if the phone misses a limit, and **after part 4** for the maintainer's eye on the lab.

## Who does what

One workflow a wave, nine agents in all. Sonnet builds and reviews; Opus takes over a thread that is stuck.

| Wave | Agents, side by side | Needs |
|---|---|---|
| 1 | Task 1 | |
| 2 | **a** Tasks 2, 3, then **b** Tasks 4, 5 · **c** Task 6 · **d** Task 8 | the types and assets of Task 1; **b** draws the plans **a** lays out |
| | one reviewer over the four, then the coordinator puts them in stack order | wave 2 |
| 3 | Tasks 7, 9 | wave 2 joined |
| 4 | Tasks 10, 11, then one reviewer over the whole stack | wave 3 |

In wave 2 each agent works in its own worktree and touches only its task's files. Shared files (`ServiceBindings`, `DispatchersModule`, `RootViewModel`, `MainActivity`, `build.gradle.kts`) belong to agent **c**, but for the test resources, which Task 1 adds. Agents b, c and d meet only through the interfaces Task 1 writes; the coordinator binds them when the branches are joined (`ClothStudios`, `ClothNames`, `ringOf`). The coordinator joins the branches, opens the PRs and takes the phone's measures. Gradle runs of parallel agents use `--no-daemon -Dorg.gradle.jvmargs=-Xmx3g` and only their own test classes.

## Global Constraints

- `packages/cloth/src` does not change, so `CLOTH_VERSION` and every iOS file stay as they are. A generated file is never edited.
- Golden tolerance `1e-4` for lengths, `0.01` for the ring. Never loosened, and no golden number is edited to pass.
- Lengths are dp wherever the package says points. Density is the screen's, 3 at most. Cotton is drawn at twice it, then each pixel is the mean of four.
- One picture at a time, never on the main thread. The studio closes after 20 s without work and when the app stops. Nothing runs at rest.
- On the cover nothing stands in for what is not drawn yet. The flat cloth shows only for what cannot be drawn at all.
- Nobody's name or drawing survives a sign-out: memory, disk, and work under way.
- Cloth is laid left to right whatever the language, and is silent for TalkBack: whoever lays it out says the names.
- `core` never imports `features`; `core/common/cloth` imports no `android.*`. No `Dispatchers.*` outside `DispatchersModule`. `runCatchingCancellable`, log tag `cloth`, and never a name in a log. No colour literal in `features/` or `core/ui`.
- Home's small card keeps its garland, drawn as today. iOS and the web do not change.
- `Data safety: no change` in every PR body. No `## Lab Note`, no finding id.
- Limits on the Pixel 8, as on iPhone: 100 ms for a first band, 113 ms for a full sand, 10 ms from the disk, 40 MB above rest while drawing, no frame over 33 ms in the opening.
- **The phone holds the maintainer's real app.** Labs are installed with `-PlabApp` only, and nothing is uninstalled.

**Shell:**

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ANDROID_HOME=$HOME/Library/Android/sdk
```

**Gate of a task**, from `apps/android`: `./gradlew :app:testDebugUnitTest --tests '<its classes>' ktlintCheck`. **Gate of a part:** `./gradlew -Dorg.gradle.jvmargs=-Xmx6g ktlintCheck lint testDebugUnitTest compileDebugScreenshotTestKotlin assembleDebug bundleRelease`, and from the root `npm run check` and `npm run test` with `--workspace=@pbbls/cloth`.

## Review Focus

1. **A month opened from Home:** its page knows no moment today, so its ring would be empty (Task 10).
2. **A wrap kept on the phone before the server sent `souls_by_presence`:** the band still shows the most present people (Task 8).
3. **A name with an emoji, or in Arabic or Chinese:** it stays on the cloth, whole, and nothing overlaps (Tasks 5 and 8).
4. **Signing out while a band is being drawn:** neither memory nor the disk keeps it (Task 6).
5. **Dark mode, a rotation, or a swipe away while the cover waits:** no blank card on return, and the opening plays once (Task 11).

---

## Part 1

### Task 1: The generator writes Android's copies

**Files:**
- Create: `packages/cloth/scripts/android/outputs.ts`, `packages/cloth/scripts/android/plans-golden.ts`
- Modify: `packages/cloth/scripts/outputs.ts`, `outputs.test.ts`, `packages/cloth/CLAUDE.md` ("What Android gets"), `.github/workflows/android.yml` (`packages/cloth/golden/**`, both lists), `apps/android/app/build.gradle.kts` (the golden folder in `test` and `debug`, under names that cannot meet the stones')
- Create: `core/common/cloth/ClothTypes.kt`, `ClothPlan.kt`, `core/data/cloth/ClothJob.kt` (types only)
- Generated: `assets/cloth/{cotton_weave,cotton_light,patch_weave,patch_light,cloth_sand}.frag`, `cloth.vert`, `letters.json`; `core/common/cloth/ClothData.kt`, `ClothAlphabetData.kt`; `packages/cloth/golden/plans.json`

**Interfaces, produced for every other task** (in `core/common/cloth`, the last three in `core/data/cloth`):

```kotlin
sealed interface ClothPiece                                  // data classes: equal when the same cloth
data class ClothBand(val width: Double, val height: Double, val centre: Double, val ends: Boolean,
                     val marks: List<ClothMark>, val names: ClothStrip?) : ClothPiece
data class ClothMark(val x: Double, val side: Double, val strokes: List<SignStroke>?, val stitch: ClothStitch = ClothStitch.BACK)
data class ClothStrip(val top: Double, val height: Double, val texts: List<ClothName>)
data class ClothName(val text: String, val x: Double, val size: Double)
data class ClothTongue(val end: TongueEnd) : ClothPiece
data class ClothPatch(val radius: Double, val shape: PatchShape, val threads: PatchThreads, val ground: PatchGround,
                      val stitching: Int, val scallop: List<List<Int>>?, val strokes: List<SignStroke>?) : ClothPiece
data class ClothSand(val side: Double, val pebbles: List<RingPebble>) : ClothPiece { companion object { const val MONTH_SIDE = 361.0 } }
data class RingPebble(val day: Int, val intensity: Int)
data class ClothSeat(val x: Double, val y: Double, val width: Double)

enum class ClothMaterial { COTTON, PATCH, SAND }
class ClothUniform(val name: String, val values: DoubleArray)
class ClothColumn(val x: Int, val width: Int, val drawnX: Int, val drawnWidth: Int, val drawnHeight: Int, val letters: LetterSlice?, val uniforms: List<ClothUniform>)
class LetterSlice(val x: Int, val y: Int, val width: Int, val height: Int)
class ClothTable(val width: Int, val height: Int, val floats: FloatArray)
class ClothPlan(val material: ClothMaterial, val width: Int, val height: Int, val pad: Double, val perPoint: Double,
                val columns: List<ClothColumn>, val thread: ClothTable?, val outline: FloatArray?, val unsewn: List<Int>)

interface ClothNames {                                                       // names as they can be sewn, in points
    fun sewn(name: String, size: Double, widest: Double): String
    fun width(text: String, size: Double): Double
}
class ClothJob(val piece: ClothPiece, density: Float, val night: Boolean)    // equal by value; density 3 at most; `key` lazy, as StonePictureJob's
interface ClothPainting { suspend fun paint(job: ClothJob): Bitmap; suspend fun close() }
fun interface ClothStudios { suspend fun open(): ClothPainting }
```

`SignStroke` is the stones'. Enum names are the package's slugs in capitals, each with its `slug`.

- [x] **Step 1: Failing tests** in `outputs.test.ts`: the shaders are `PROGRAMS`' sources, byte for byte but for the mark after `#version` and the `noise3` rename if that name appears; `letters.json` holds the signs of `src/data/letters.json` with the hand's lines already in place; the alphabet's Kotlin gives for every sign and every kerning pair what `widthOfName` uses; the version equals `CLOTH_VERSION`, whose value has not moved.
- [x] **Step 2: Write it.** `ClothData.kt` holds `ENGINE_VERSION`, `CLOTH`, `THREAD_SETS`, `NAME`, `LETTERING`, `STITCHES`, `limits.ts`, `TONGUES`. Long tables are split in chunks: one large initialiser breaks the class (see the icons' enum).
- [x] **Step 3: `plans.json`**, from `planOf`: bands of 1, 2, 5 and 12 people with the drawings of `inputs.json`, the nine hard drawings in the three stitches, a name that cannot be sewn, both tongues, the five patch shapes at the four stages with and without a scallop, the three months' sands; densities 2, 2.625 and 3, by day and by night. Each gives the whole plan but for the thread table, kept whole for three pieces and elsewhere as its size, its first and last rows and the sum of each of its columns. Under 1 MB.
- [x] **Step 4: Run** cloth's `generate`, `check`, `build`, `test`. `git status` shows no change under `apps/ios`. **Commit** `feat(core): write the android copies of the cloth`.

### Task 2: Thread, letters, ring and row

**Files:** create `core/common/cloth/{ClothAlphabet,ClothLines,ClothThread,ClothRing,ClothOutline}.kt`; tests beside, and `GoldenCloth.kt` in `src/test`. Modify `core/common/stones/StoneSign.kt` only if the scale it read a drawing at (`sign.drawn`) is not exposed: one property added, nothing that changes a stone.

**Produces:**

```kotlin
object ClothAlphabet { fun width(text: String, size: Double): Double? }          // null: a sign is missing. No file is read
class ClothLines(open: () -> InputStream) { fun of(text: String, spacing: Double): Lettered? }
fun threadOf(strokes: List<SignStroke>?, room: Double): ClothThread?
fun ringOf(pebbles: List<RingPebble>): List<ClothSeat>
fun outlineTable(shape: PatchShape, radius: Double, scalloped: Boolean): FloatArray
```

- [x] **Step 1: Failing tests.** `ringOf` gives the nine months of `golden/ring.json`, each place to 0.01. `threadOf` gives the thread tables of `plans.json`. `ClothAlphabet.width` agrees with `ClothLines.of` for "Mara", "Grand-Maman", "Zoé", "Øystein", "D'Arcy", "Łukasz", accents composed or not; "李" is null. The cases of `thread.test.ts`, `letters.test.ts` and `outline.test.ts`.
- [x] **Step 2: Port**, function for function and with the same names inside. Traps: `for..of` on a string walks code points; `Math.hypot` is not written the same everywhere, and **a crowded month turns a last digit into points**. If a golden month fails, port V8's `hypot` and its `sin` and `cos` (`StrictMath`) before looking elsewhere. If it still fails, stop.
- [x] **Step 3: Run, commit** `feat(android): read the cloth's thread, letters and ring`.

### Task 3: The plan

**Files:** create `core/common/cloth/ClothPlanner.kt`; test `ClothPlanGoldenTest.kt`.

**Produces:** `class ClothPlanner(private val lines: ClothLines) { fun of(piece: ClothPiece, density: Double, night: Boolean): ClothPlan }`

- [x] **Step 1: Failing test:** every entry of `plans.json`: size, pad, columns, slices, uniforms, thread, outline, unsewn. A failure prints the path of each wrong number. And the cases of `plan.test.ts`.
- [x] **Step 2: Port `plan.ts`.** Extend `ArchitectureBoundaryTest`: `core/common/cloth` imports only `kotlin`, `kotlinx.serialization`, `java`, `core/common`.
- [x] **Step 3: Run, commit** `feat(android): plan a piece of cloth`.

## Part 2

### Task 4: The painter

**Files:** create `core/data/cloth/{ClothPainter,ClothLetters}.kt`; modify `core/data/stones/StoneGl.kt` (an `R8` format, data given as bytes, a whole array of `vec3` or `vec4` set at once); tests `ClothLettersTest.kt`.

**Produces:**

```kotlin
class GlClothStudios(context, thread: CoroutineDispatcher) : ClothStudios    // the thread is Task 6's @ClothDispatcher
class ClothLetters(context) : ClothNames {
    fun mask(names: List<ClothName>, strip: ClothStrip, pad: Double, slice: LetterSlice, perPoint: Double): ByteArray
}
```

- [x] **Step 1: Failing tests for the names** (Robolectric, native graphics): "👨‍👩‍👧 Ana" becomes "Ana"; a name of emoji alone becomes empty; a cut name ends in "…" and is no wider than asked; spaces collapse; "محمد" keeps its letters; two slices of one name agree, pixel for pixel, where they overlap.
- [x] **Step 2: Names.** Ysabeau at weight 500 through the framework's `Typeface.Builder`, spaced and thickened as `LETTERING` says. The system's fonts take over by themselves for other scripts. One taller than its strip is made smaller until it is whole, as `ClothLetters.outline` does on iOS.
- [x] **Step 3: The passes**, as `renderer.ts` and `ClothPainter.swift` run them: for each column a weave into `rg32f` and `rgba8`, then its light, then the reduction by one bilinear tap. The sand has one pass. Row 0 is at the top of the cloth; the bitmap is premultiplied. `rg32f` needs `GL_EXT_color_buffer_float` itself, where the stones also take the half: without it, this phone draws no cloth. Textures go with the picture. A lost context is a `StoneGlException` with `lost`.
- [x] **Step 4: Programs kept** through `StoneProgramFiles` with a folder of their own (`cloth-programs`), so that neither engine's cleaning removes the other's.
- [x] **Step 5: Commit** `feat(android): draw cloth off screen`.

### Task 5: The cloth lab, and the figures

**Files:** create `src/debug/…/ClothLabActivity.kt` with its launcher entry. To compare, `npm run compare:pictures --workspace=@pbbls/stones`.

- [x] **Step 1:** Pages: the bands in the three stitches, by day and by night; the nine hard drawings; the three sands on white, night and a wallpaper's paper; **the patches, every shape, set, ground and stage**; both tongues. An intent extra writes every picture and the time of each to the app's external files.
- [x] **Step 2:** On the emulator, compare each picture with the browser's (`pictures`), at the same density. No seam between columns. **The agent looks at every pair**, and explains or fixes each difference.
- [x] **Step 3 (coordinator, on the Pixel 8):** the table of limits, first drawing and median of twenty. **Stop if one is missed.**
- [x] **Step 4: Commit** `feat(android): a lab for the cloth`.

## Part 3

### Task 6: The pictures, kept

**Files:** create `core/data/cloth/{ClothPictures,ClothPictureStore,LocalClothPictures}.kt`; modify `core/data/stones/StonePictureStore.kt` (folder, version and format become parameters; the stones' values stay the defaults), `di/DispatchersModule.kt` (`@ClothDispatcher`, one background thread), `di/ServiceBindings.kt`, `RootViewModel.kt`, `MainActivity.kt`, `testing/PebblesTestHarness`; create `testing/FakeClothPictures.kt`; tests `ClothPicturesTest.kt`, `ClothPictureStoreTest.kt`, and `RootViewModel`'s sign-out test.

**Consumes:** `ClothStudios`, `ClothJob`, `ClothNames` of Task 1, and the ring as a `(List<RingPebble>) -> List<ClothSeat>` given to the constructor. All are fakes in the tests.

**Produces:**

```kotlin
sealed interface ClothPicture { data object Waiting; data object Failed; class Ready(val image: ImageBitmap) }
@MainThread interface ClothPicturing {
    fun peek(job: ClothJob): ClothPicture                            // snapshot state: whoever reads it is told of a change
    fun ask(job: ClothJob): Flow<ClothPicture>                       // wanted while collected
    suspend fun seats(pebbles: List<RingPebble>): List<ClothSeat>    // off the main thread; twelve months remembered
    val names: ClothNames                                            // for whoever lays a band out
    fun forget(); fun setPaused(paused: Boolean); fun trimMemory()
}
```

- [x] **Step 1: Failing tests**, those of `ClothPictures*Tests.swift` that are not about Metal: one drawing at a time, first asked first drawn; two asks of a job draw once; who leaves takes nothing from the others; a kept picture opens no studio; three losses in a row end drawing for the launch; a job that fails by itself leaves the others; paused, nothing is drawn; 20 s of rest closes the studio. Sign-out during a drawing: nothing delivered, nothing in memory, no file. `seats` asked twice at once works once; a failure gives each stone its day's own place, `90° + day × 360/32` at radius 131.
- [x] **Step 2: Write it.** 24 MB in memory; 64 MB on disk under `cacheDir/cloth-pictures`, `WEBP_LOSSLESS`. `CLOTH_PICTURE_VERSION` names them: `ENGINE_VERSION` and a number of Android's own.
- [x] **Step 3: Wire it** wherever `StonePicturing` is: sign-out, `setPaused`, `trimMemory`, the local. The stones' store tests pass untouched.
- [x] **Step 4: Commit** `feat(android): keep the pictures of the cloth`.

### Task 7: Cloth on a screen

**Files:** create `core/ui/cloth/{ClothImage,ClothFlat}.kt`; modify `core/ui/stones/StonePictureImage.kt` and `MomentStone.kt` (`hiddenUntilDrawn: Boolean = false`, which keeps today's silhouette by default); tests `ClothImageTest.kt`, and two cases in `StonePictureImageTest.kt`.

**Produces:** `@Composable fun ClothImage(piece: ClothPiece, modifier: Modifier = Modifier, awaited: ClothAwaited = ClothAwaited.FLAT)`, with `enum class ClothAwaited { FLAT, NOTHING }`.

- [x] **Step 1: Failing tests.** The layout box is the cloth's and the picture overflows it by `pad`. A kept picture is there on the first frame. `NOTHING` shows nothing while it waits, then fades in over 350 ms; failed, it shows the flat cloth. When the theme changes, the former picture stays until the new one is ready. Another piece never shows the former's. It has no semantics.
- [x] **Step 2: Write it.** The picture is placed on whole pixels and never stretched. The flat cloth is `ClothFlat.swift`'s: shape, glyph as strokes, name as text. The sand has none.
- [x] **Step 3: Commit** `feat(android): lay cloth on a screen`.

## Part 4

### Task 8: The cover's numbers

**Files:** modify `core/model/wrap/{MonthWrap,MonthWrapDto}.kt`, `core/model/home/HomeWrap.kt`; create in `features/path/wrap/month/cover/`: `CoverLayout.kt`, `CoverBand.kt`, `CoverStone.kt`, `CoverSweep.kt`; modify `wrap/copy/WrapCopy.kt`, both `strings.xml`; tests mirror the iOS ones, name for name.

**Produces:** `MonthCover.soulsByPresence: List<String>`, never missing, and:

```kotlin
data class CoverLayout(val side: Int, val ringTop: Double) { companion object {
    const val FOOT = 27.0
    fun fitting(width: Double, height: Double, bandHeight: Double?): CoverLayout
    fun height(width: Double, bandHeight: Double?): Double } }
data class CoverBand(val people: List<String>, val piece: ClothBand) { companion object {
    const val NAME_SIZE = 13.0
    fun of(cover: MonthCover, lookups: WrapLookups, cardWidth: Double, textScale: Double, names: ClothNames): CoverBand? } }
class CoverStone(val rank: Int, val inputs: StoneInputs, val size: ValenceSizeGroup, val polarity: ValencePolarity, val x: Double, val y: Double, val width: Double)
object CoverSweep { fun origin(turns: List<Double>): Double; fun landing(place: Double): Double; fun turn(day: Int, seat: ClothSeat): Double; fun shown(place: Double, elapsed: Double): Double }
```

- [x] **Step 1: Failing tests**, every case of `CoverBandTests`, `CoverLayoutTests`, `CoverStoneTests`, `CoverRingTests` and `WrapPayloadDecodingTests` about the cover, with their figures. Among them: the key missing gives the persons' order, and persons missing too gives `soulsInOrder`; someone this phone cannot name is skipped and the next takes the place; longer names leave fewer people rather than overlap; `CoverDay.day` counts from 0 and the ring from 1; no stone without its moment; the lowest stone last.
- [x] **Step 2: Port the four Swift files**, constants included: room 46, glyph 36 centred at 31, strip at 51, foot 9, gaps 6 to 38, inset 16, overhang 3, five people, text scale 1 to 1.5; `RISE` 0.35, `TAPER` 0.3, `BEFORE` 0.05.
- [x] **Step 3: The words:** `withPeople` ("With Mara, Elio and Jules" / "Avec Mara, Elio et Jules") and `coverSpoken` ("October 2026. Twenty-four pebbles, six people."), from iOS's catalog.
- [x] **Step 4: Commit** `feat(android): measure the cover and its band`.

### Task 9: The cover, in the lab

**Files:** create `cover/{CoverRing,MonthCoverCard}.kt`, `src/debug/…/CoverLab.kt` (a tab of the cloth lab); test `MonthCoverCardTest.kt`.

**Produces:** `@Composable internal fun CoverRing(wrap, lookups, seats: List<ClothSeat>, side: Dp, modifier)` and `@Composable internal fun MonthCoverCard(wrap: MonthWrap, lookups: WrapLookups, modifier: Modifier = Modifier)`, which fills the size given.

- [x] **Step 1: Failing tests.** The band is the card's width plus 6 and is not clipped by it; the ring is. The card says one heading, `coverSpoken`, and the band says `withPeople` with full names. A month with nobody has no band and a centred ring. Right-to-left, the ring does not turn over.
- [x] **Step 2: Write them.** Stones are upright `MomentStone`s with `hiddenUntilDrawn`, asked for in the order of the days, before any other on screen. The title shrinks with the ring and grows no further than the default text size. When the month changes, the former ring stays until the new seats are known.
- [x] **Step 3: The lab:** 0, 1, 2, 3 and 9 people; 1, 24 and 60 pebbles; cards of 351 × 440, 369 × 640, 416 × 740; text at 1, 1.5 and 2; French; day, night and a wallpaper scheme.
- [x] **Step 4: Look** beside the iPhone's own renders of the same months. Every stone sits in its own furrows. Names keep 4.5 to 1. **Commit** `feat(android): lay the month's cover out in the lab`. **Stop for the maintainer.**

## Part 5

### Task 10: The cover in the wrap

**Files:** modify `month/{MonthDeck,MonthDeckCard,MonthDeckEnd,MonthPage,MonthCover,Garland}.kt`, `features/home/wraps/{HomeWrapViewModel,HomeWrapScreen}.kt`, `month/HomeWrapPage.kt`, `core/ui/HomeSlots.kt`, `navigation/PebblesEntryProvider.kt`, `core/data/MomentReadService.kt`, `testing/FakeMomentReadService`, both `strings.xml`; tests `MonthDeckTest`, `MonthDeckPagerTest`, `HomeWrapViewModelTest`, `MomentReadServiceTest`.

**Produces:** `MomentReadServicing.loadPathBetween(start: Instant, end: Instant): List<PathMoment>`, `path_moments` filtered on `happened_at` (`gte`, `lt`) as iOS does; `HomeWrapUiState.Revealed.moments: Map<String, PathMoment>?`.

- [x] **Step 1: Failing tests.** The deck's cover has no margin, month or stepper, moves as its card does, and the other cards still count it: step 0 of 9. The end card shows the ring settled and no band. The plain page shows the cover as a card of `CoverLayout.height`. Home reads the month's moments, a day more on each side, as soon as the sheet opens; the deck waits for them 3 s at most; a failed read still shows the month.
- [x] **Step 2: Write it.** Ids are compared in lower case. The pager's `takesTouch` still covers the whole page, and the band, which hangs outside the paper, turns with its card.
- [x] **Step 3: Remove what no longer shows:** the summary, the persons in order, the colophon, the glyphs in the ring, their strings and tests. `Garland` becomes Home's alone: its card is pixel for pixel the same before and after.
- [x] **Step 4: Commit** `feat(android): a month's cover in sand and cotton`.

### Task 11: The opening

**Files:** modify `intro/{IntroBeat,IntroScore,IntroStage,IntroClock}.kt`, `cover/{CoverRing,MonthCoverCard}.kt`; tests `IntroScoreCoverTest`, `IntroClockTest`, `CoverWaitTest`, `MonthPageIntroTest`, `MonthPageReplayTest`.

**Produces:** `IntroKey.Sand` and `IntroKey.Band`, in place of `Course`, `Leaf`, `Numeral`, `Soul`, `Summary`, `Names`, `Colophon`, `Slot`, `Seal`; `IntroScore.cover(stones: List<IntroCoverStone>, band: Boolean)`; `IntroHost(…, ready: Boolean = true)`, which registers its beats only once ready.

- [x] **Step 1: Failing score tests**, those of `IntroScoreCoverTests.swift`: the first stone at 0.4 s, a whole turn in 1.4 s, the sand from 0.4 s and never ahead of a stone, the band 0.1 s after it with the `knot` tick. Stones closer than `IntroHaptics.FLOOR` share one tick, the firmer. A stone not loaded has a beat and no tick.
- [x] **Step 2: Failing clock tests.** On top but not ready: waiting, unrecorded. Left and back: it plays once. Skipped while waiting: settled. Replayed: ready at once. The wait is 550 ms at most after the seats, counts only while the page is focused, and a change of theme does not start it again.
- [x] **Step 3: Write it.** The sand comes round under a sweep mask carried in the paint (`ComposeShader`, `DST_IN`): HWUI ignored a `DstIn` layer on the Pixel 8. At rest there is no mask and no layer.
- [x] **Step 4:** Watch 1, 24 and 60 pebbles in the lab, then the plain page under TalkBack and Remove animations. **Commit** `feat(android): the month's stones lead, the sand follows them`.

## Part 6

### Task 12: On the phone, and closing

- [x] **Coordinator, on the Pixel 8:** the limits, in a release build; 24 and 60 pebbles, never drawn and kept; the weight added to the bundle.
- [ ] **Screens** of every state, day and night, in `~/Documents/project/pbbls/screens-<date>/`, then the Arkaik screenshots and the month's view (`update_node`).
- [x] **Docs:** the decision log (the cover on Android, A1, A2, A5), `apps/android/CLAUDE.md` (the fifth local, the cloth's three layers, the new dispatcher), this plan's figures and lessons.
- [ ] **By the maintainer, signed in:** a past month opened from Home and from the Path; throwing the cover away and back; TalkBack; the ring outdoors; sign out, sign in, then a month: nobody else's names.

## Not in this part

Patches on the cover and on the profile (parts 4 to 6 of the spec, to be built with iOS), the band on an opened pebble (still in the lab on iOS), the choice of stitch for each person, the lone tag (#1998), wallpaper colours for the cotton, and the web.

## Figures, Pixel 8, 2027-01-02

The lab app without R8, compiled ahead as the Play Store's builds mostly are (`cmd package compile -m speed`).

| | Limit | Found |
|---|---|---|
| First band after an install, programs just built | 100 ms | 107 to 124 ms, **missed**, once an install |
| First sand after an install | 113 ms | 104 to 106 ms |
| First band or sand of a launch, programs kept | 100 and 113 ms | 62 and 65 ms |
| Later ones, median | | 17 and 40 ms |
| Read from the disk, median of 20 | 10 ms | band 8.4 ms; sand 14.6 ms, **missed** |
| Memory above rest, a cover's two drawings | 40 MB | 39.7 to 41.2 MB |
| Frames once the cover opens, 24 or 60 pebbles | 33 ms | 20 to 34 ms |
| Frames while the page is composed, still empty | | one or two, 53 to 150 ms (one of 250). Not compared with the former page |
| Frames at rest | 0 | 0 |

All of the drawing and reading is off the main thread, behind the cover's own wait of 550 ms. Not measured: a release build with R8, and the weight added to the bundle.

## Lessons learned

- **A lab build is interpreted**, and two to three times slower than what people run. Compile it before believing a figure: half of the limits "missed" at first were that.
- **The driver still works at a program's first draw**, built or not. Building ahead takes half of the delay away, not all of it.
- **Home knows no moment.** Whatever draws stones there has to read the moments and the emotions, and read them again when the reader tries again. The iPhone has the same gap after a failed read.
- **An agent's screen recording starts when told, not when the lab is in front.** Check what is in front first.

## Owed

- The maintainer, signed in: the last point of Task 12, and the cover beside the iPhone's.
- iOS: read the month's moments again after a failed read (`HomeWrapSheet`).
- Small: on a change of theme the stones go blank for a few frames; cloth is not drawn in `screenshotTest`.
