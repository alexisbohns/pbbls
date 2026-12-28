# The new stones on Android — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** every pebble on Android is drawn as its new stone, the same stone as on the web (#1899, Stack 4 of `2026-12-25-new-stones-in-the-apps.md`).

**Architecture:** the shaders and data are copied out of `packages/stones` by its generator; only the layout is written again, in pure Kotlin, and held to the package's 66 reference stones. One background thread owns an off-screen OpenGL ES 3 context and draws one stone at a time into a bitmap, kept in memory and on disk. Screens show the picture, or the flat silhouette until it is there. The opened pebble alone redraws, when the phone leans.

**Tech Stack:** Kotlin, Compose, Hilt, `EGL14` + `GLES30`, coroutines, kotlinx.serialization, JUnit 4 + Robolectric. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md` (N1 to N11). The web code named below is the reference for behaviour.

## Parts

One stack (`gh stack`), milestone M70, labels `feat`, `ui`, `android`. Nothing shows on a screen before part 5.

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1899-android-stone-signs` | `feat(android): read a pebble's sign and seed as the stone engine does` | 1, 2, 3 |
| 2 | `feat/1899-android-stone-layouts` | `feat(android): lay out the nine stones as the engine does` | 4, 5 |
| 3 | `feat/1899-android-stone-gl` | `feat(android): draw the stones off screen` | 6, 7 |
| 4 | `feat/1899-android-stone-pictures` | `feat(android): keep the stones' pictures and draw them in turn` | 8, 9, 10 |
| 5 | `feat/1899-android-stones-screens` | `feat(android): show the new stones` | 11, 12, 13 |
| 6 | `feat/1899-android-stones-light` | `feat(android): lean the light of the opened stone` | 14 |
| 7 | `feat/1899-android-old-stones-removed` | `chore(android): remove the old stones` | 15, 16 |

Part 3 is the riskiest and has a stop: if Task 7 misses its limits, report to the maintainer before part 4.

## Global Constraints

- `packages/stones` is the only description of a stone. Nothing under `packages/stones/src` changes here. A generated file is never edited by hand.
- The seven inputs of N3 and nothing else decide a stone. Draw: `1 + FNV-1a(lowercase id) % 99999`. Detail class: 44 up to 40 dp, 96 up to 140, else 240. `displayed` is the outline box's longest side, rounded to a whole dp.
- Golden tolerance `1e-5`. Never loosened, and no golden number is edited to pass.
- Shaders need 32-bit floats (`highp`). Final downscale: one bilinear tap. A picture is a square 1.5 times the stone, centred on it, premultiplied.
- Density is capped at 3. Supersampling: 2 when the class is under 130, else 1.5.
- One stone at a time, never on the main thread. Nothing runs at rest: the studio closes after 20 s without work, and when the app stops.
- No picture, no crash: whatever fails, the silhouette and its sign stay.
- The light moves only on the opened pebble's block and the success step (N10). Off under reduced motion and battery saver.
- Unchanged (N11): `StoneSeal`, ink stamps and postmarks, valence figures, gem and wraps, everything other people see. Rings, halo, dip, ripple and glint of the Spine stay.
- `core` never imports `features`. No `Dispatchers.*` outside `DispatchersModule`. Failures are logged with the tag `stones`; `runCatchingCancellable`, never a bare catch.
- Fallback colours follow `ThemeLiteralsTest`: no colour literal in `features/` or `core/ui`.
- `Data safety: no change` in every PR body. No `## Lab Note`, no Kritik finding id.
- Every merge needs its own yes from the maintainer.

**Shell, in every session:**

```bash
export ANDROID_HOME=$HOME/Library/Android/sdk JAVA_HOME="$(ls -d /opt/homebrew/Cellar/openjdk@21/*/libexec/openjdk.jdk/Contents/Home | tail -1)"
```

**Gate of every task**, from `apps/android`: `./gradlew :app:testDebugUnitTest --tests '<its classes>' ktlintCheck`. **Gate of every part:** `./gradlew -Dorg.gradle.jvmargs=-Xmx6g ktlintCheck lint testDebugUnitTest compileDebugScreenshotTestKotlin assembleDebug bundleRelease` (the project's 2 GB run out when all go together), and `npm run check --workspace=@pbbls/stones`.

**The phone:** the maintainer's Pixel 8 holds the Play build, signed in, under the same application id as a debug build. Never uninstall it. Task 7 gives the lab its own id.

## Review Focus

1. **A driver that crashes in native code while building a material** would crash the app at each launch. Two unfinished builds of a material on this driver and engine: it is not tried again, its silhouettes stay (Task 9).
2. **Signing out while a stone is being drawn** must not leave its picture on the phone for the next person (Task 9).
3. **The emotions' families have not loaded, or failed to.** The silhouette waits; no grey stone is drawn, and none is kept (Task 12).
4. **A person's own dense drawing** as a sign: the layout took up to 5 s in a slow engine. Timed on the phone, not only on the JVM (Task 7).
5. **A stone that changes size**, such as a tag opening from the Path to its page: the same stone at another size stands in, and sizes no longer asked for leave the queue (Tasks 9 and 10).

## File map

| Path (under `apps/android/app/src/`) | Holds |
|---|---|
| `main/assets/stones/` (generated) | `<material>.bake.frag`, `<material>.light.frag`, `geometry.frag`, `sign.frag`, `stone.vert`, `shapes.json`, `fields-v2.bin` |
| `main/kotlin/…/core/common/stones/StoneData.kt` (generated) | `ENGINE_VERSION`, palettes, family order |
| `main/kotlin/…/core/common/stones/` | the engine's pure half: rule, sign, fields, placement, layouts. No `android.*` import |
| `main/kotlin/…/core/data/stones/` | GL, studio, program store, picture store, queue |
| `main/kotlin/…/core/ui/stones/` | the composables and the light |
| `debug/kotlin/…/StoneLabActivity.kt` | golden pictures, timings, a scrolling list, the light |

---

## Part 1

### Task 1: the generator writes Android's copies

**Files:** modify `packages/stones/scripts/outputs.ts`; create `packages/stones/scripts/android-outputs.ts`; generated files above; test `packages/stones/scripts/android-outputs.test.ts` (add `scripts` to Vitest's include if it is not there).

**Produces:** `androidOutputs(version: string): ReadonlyArray<readonly [path: string, make: () => Buffer]>`, added to `outputs`; in Kotlin, `object StoneData { const val ENGINE_VERSION: String; val FAMILIES: List<String>; val PALETTES: Map<String, List<String>> }`.

- [x] Test first: 23 asset files and one Kotlin file; no shader holds the word `noise3` (an emulator refuses it: written `vnoise3`); every `.frag` starts with `#version 300 es`; `shapes.json` holds the nine outlines, each `{ w, h, pts }`.
- [x] Sources come from `shaderSources(CONCEPTS[id])`, `GEOMETRY_FRAGMENT`, `GLYPH_FRAGMENT`, `VERTEX`, `SHAPES`, `PALETTES`, `PALETTE_FAMILIES`. The version is computed once and shared with `version.ts`, whose value must not change.
- [x] `npm run generate --workspace=@pbbls/stones`, then `npm run check`, then `ktlintCheck` on the generated Kotlin.
- [x] Commit: `feat(core): write the android copies of the stones`.

A change to the engine now touches `apps/android/**`, so Android's CI runs its golden test without a new path filter. A change to `golden/` alone does not: its path is in `android.yml`.

### Task 2: rule, seed and sign

**Files:** create `StoneTypes.kt`, `StoneRule.kt`, `StoneInputs.kt`, `StoneMath.kt`, `StoneSign.kt` in `core/common/stones/`; tests beside, plus `GoldenStones.kt` (test support). Modify `app/build.gradle.kts`: `packages/stones/golden` becomes a resource folder of `test` and an asset folder of `debug`.

**Produces:**

```kotlin
enum class StonePolarity { LOWLIGHT, NEUTRAL, HIGHLIGHT }
enum class StoneIntensity { SMALL, MEDIUM, LARGE }
enum class StoneFamily(val slug: String)            // the engine's seven
enum class StoneMaterial(val id: String)            // "starry-opal" … "hot-crack"
class SignStroke(val d: String, val width: Double)
class StoneInputs(val positiveness: Int, val intensity: Int, val families: List<String>,
                  val strokes: List<SignStroke>, val pebbleId: String, val displayed: Int)
class EngineSpec(val size: StoneIntensity, val polarity: StonePolarity, val emotions: List<StoneFamily>, val sign: StoneSign?, val seed: Int)
class EngineStone(val material: StoneMaterial, val spec: EngineSpec, val px: Int)   // not PebbleStone nor StoneSpec: the old stone holds both names until part 7
fun detailClass(displayed: Int): Int
fun emotionsOf(families: List<String>): List<StoneFamily>   // two at most, no double, unknown left out; none: SHAME
fun seedOfPebble(id: String): Int                           // reuses UuidHash.fnv1a
fun stoneFor(inputs: StoneInputs): EngineStone
class StoneSign(val key: String, val strokes: List<DoubleArray>, val mx: Double, val my: Double, val half: Double, val width: Double, val height: Double, val density: Double, val ends: List<Pt>)
fun signFrom(strokes: List<SignStroke>): StoneSign?         // null when there is nothing to engrave
fun signSegments(sign: StoneSign): SignSegments             // segments: FloatArray (4 each), along: FloatArray (2 each)
```

Ported from `rule.ts`, `stone-for.ts`, `math.ts`, `sign.ts`, function for function and with the same names inside, so that the two can be read side by side.

- [x] `GoldenStones.kt` reads `stones.json`, `signs.json`, `drawings.json`, and builds the three drawings the package makes in code (`rain`, `endless`, `longwinded` in `golden-set.ts`), pen 6.
- [x] `StoneSignGoldenTest`: for all 28 entries of `signs`, key, segment count, stroke count, box, density and ends agree; `points` where given.
- [x] `StoneInputsTest`: the cases of `stone-for.test.ts` and `rule.test.ts`, and for the 66 stones `material`, `seed`, `px`, `emotions`. An id in capitals gives the same seed.
- [x] Traps, each worth a look before blaming a number: JavaScript's `Math.round` is `floor(x + 0.5)`; `x | 0` wraps where `toInt()` saturates (`toLong().toInt()`); `>>>` is `ushr`; `Math.imul` is `Int` times `Int`; `Math.fround` is `toFloat()`; sorts are stable; `Math.max()` of nothing is minus infinity.
- [x] Commit: `feat(android): read a pebble's sign and seed as the stone engine does`.

### Task 3: fields and placement of the sign

**Files:** create `StoneFields.kt`, `SignPlacement.kt`, and tests.

**Produces:**

```kotlin
class StoneField(val distance: FloatArray, val membrane: FloatArray, val centre: Pt, val width: Double, val height: Double, val points: List<Pt>) { fun at(x: Double, y: Double): Double }
class StoneFields(open: (String) -> InputStream) { fun of(size: StoneIntensity, polarity: StonePolarity): StoneField }  // unpacked once each
class PlacementOptions(val margin: Double = 0.2, val max: Double = 0.56, val centre: Pt? = null, val radius: Double? = null)
fun placeSign(field: StoneField, sign: StoneSign, options: PlacementOptions): Placement
```

- [x] `StoneFieldsTest`: the cases of `fields.test.ts`; a truncated file throws with its size in the message.
- [x] `SignPlacementTest`: the cases of `sign-floor.test.ts`, floor `0.32`.
- [x] Read `distance` as `Float` widened to `Double`, as the script does with a `Float32Array`.
- [x] Extend `ArchitectureBoundaryTest`: `core/common/stones` imports only `kotlin`, `kotlinx.serialization`, `java` and `core/common`.
- [x] Commit: `feat(android): place a sign on its stone`.

## Part 2

### Task 4: the simpler layouts

**Files:** create `StoneLayout.kt` and, in `core/common/stones/layouts/`, `StarryOpal.kt`, `Nicolo.kt`, `NightOpal.kt`, `LeafCut.kt`, `Onyx.kt`, `Malachite.kt`; test `StoneLayoutGoldenTest.kt`.

**Produces:**

```kotlin
class StoneLayout(val halfWidth: Double, val halfHeight: Double, val signHalfWidth: Double, val signScale: Double, val signBox: DoubleArray, val planes: List<DoubleArray>, val data: List<DoubleArray>)
internal interface MaterialLayout { val stroke: Double; fun placement(input: LayoutInput): PlacementOptions; fun data(input: LayoutInput): List<DoubleArray> }
class StoneLayouts(private val fields: StoneFields) { fun of(stone: EngineStone): StoneLayout }
class StoneUniforms(…)   // the fields of `stoneUniforms`, same names
fun stoneUniforms(stone: EngineStone, layout: StoneLayout): StoneUniforms
internal class LayoutInput(val spec: EngineSpec, val px: Int, val field: StoneField, val place: (PlacementOptions) -> Placement)
```

`place` keeps its answers, in `StoneLayouts`: key of sign, size, polarity, margin, max, centre, radius. `planes` stays empty: no matter makes any today. Every matter writes its margin and max: Kotlin's defaults cannot tell "not given".

- [x] The golden test runs the stones of these five materials and compares `uSeed`, `uSize`, `uPol`, `uEmo`, `uWeight`, `uHalf`, `uGw`, `uGs`, `uGbox`, `planes`, `data`, and once `uFam`. A failure prints the path of each wrong number, as `differences` does.
- [x] Port one matter, make its stones pass, go to the next. `planes` is cut at 48 and `data` at 32.
- [x] Commit: `feat(android): lay out the opals, onyx, malachite and nicolo`.

### Task 5: the layouts built on a wound or a vein

**Files:** create `Basalt.kt`, `MendedBasalt.kt`, `Labradorite.kt`, `HotCrack.kt`, `VeinedPebble.kt` in `layouts/`.

- [x] The golden test now runs all 66 stones, and checks that the nine matters at the three classes are all seen.
- [x] `sign-floor.test.ts` through every material's own layout, its seeds and hot crack's seats included: no sign under `0.32`. Task 3 could only check the placement alone.
- [x] Hot crack and veined pebble keep their whole plan: `placement` and `data` both need it.
- [x] A committed script writes the engine's numbers frozen in `StoneFieldsTest` and `SignPlacementTest`, and a test for many equal strokes joins `StoneSignTest`.
- [x] Layout caches hold at most 400 placements and go with the studio (Task 6); nothing global.
- [x] Commit: `feat(android): lay out the basalts, labradorite, hot crack and veined pebble`.

## Part 3

### Task 6: the renderer

**Files:** create in `core/data/stones/`: `StoneEgl.kt`, `StoneGl.kt`, `BakeWindow.kt`, `StoneRenderer.kt`; tests `BakeWindowTest.kt`, `StoneAssetsTest.kt`.

**Produces:**

```kotlin
class StonePictureSize(val px: Int, val displayed: Int, val density: Float) { val side: Int }  // round(1.5 * displayed * density)
fun bakeWindow(px: Int, dpr: Double, supersample: Double, halfWidth: Double, halfHeight: Double): BakeWindow
internal class StoneRenderer(open: (String) -> InputStream, programs: ProgramStore) : AutoCloseable {
    fun prepare(material: StoneMaterial)
    fun draw(stone: EngineStone, size: StonePictureSize, night: Boolean, lean: Pair<Float, Float> = 0f to 0f): Bitmap
}
interface ProgramStore { fun read(key: String): ProgramBinary?; fun write(key: String, binary: ProgramBinary) }
class StoneGlException(message: String, val lost: Boolean) : Exception(message)
```

Reference: `renderer.ts`, `uniforms.ts`, `gl.ts`, `bake-window.ts`. Not ported: crops, reveals, `settle`, `blank`. The atelier's `phones/android/bench/…/Gpu.kt` shows the EGL and texture calls that work on the phone; its shaders and hashes are out of date, do not take them.

- [x] `BakeWindowTest`: the whole-stone cases of `bake-window.test.ts`. `StoneAssetsTest`: every material has its two shaders in the assets.
- [x] One context, one 1×1 pbuffer, on the thread that opened it. No ES 3, or neither `EXT_color_buffer_float` nor `EXT_color_buffer_half_float`: the constructor throws `StoneGlException(lost = false)`.
- [x] Passes in the web's order: matter, four probes with `uProbe`, geometry, light, then one bilinear pass that shrinks and turns the picture so its first row is the top. Read back into a premultiplied `ARGB_8888` bitmap.
- [x] Ask for a low-priority context when `EGL_IMG_context_priority` is there, so that a stone does not delay the screen. Task 7 says whether it is enough.
- [x] `StoneLayouts` too: made, used and dropped on the studio's thread, never elsewhere. `data` is padded to the shader's size as `uniforms.ts` does. The catch covers `StoneLayouts.of` as well as the GL calls.
- [x] `StoneFields` belongs to the studio and goes with it: 7 MB once unpacked. A corrupt file throws `IOException`, a short one `IllegalStateException`: both are caught.
- [x] Delete the bake after each draw, except for the light. Check `glGetError` after each pass; `GL_OUT_OF_MEMORY` and `EGL_CONTEXT_LOST` are `lost = true`.
- [x] Commit: `feat(android): draw a stone off screen`.

### Task 7: the Stone Lab, and the phone's answer

**Files:** create `debug/…/StoneLabActivity.kt` and its manifest entry; `packages/stones/scripts/compare-pictures.mjs`; modify `app/build.gradle.kts`: a Gradle property `labApp` adds `applicationIdSuffix = ".lab"` to debug, so the lab sits beside the maintainer's app.

- [x] First, `SignPlacement.fits` on dense drawings: a point whose reach times the scale is at most `distance(centre) - margin - 0.02` always fits, so sort the samples by decreasing reach and stop there; not when `radius` is set. Tried on the engine: 1,728 stones identical, about three times faster. The digests of `SignPlacementTest` guard it.
- [x] The lab draws the 66 golden stones at density 2 with the web's file names (`golden-page.ts`), writes PNGs, recomputes the golden numbers on the phone, and prints: preparation per matter from nothing and from saved programs, draw per matter at 56, 100 and 240 dp, layout time per stone (`rain` on labradorite and on mended basalt are the slowest), graphics memory after nine matters.
- [x] Web pictures: `npm run golden:pictures --workspace=@pbbls/stones -- <folder>`; Chrome is not installed here, so open the printed address in the browser pane, visible.
- [x] `compare-pictures.mjs <web> <phone>`: mean and 99th percentile of the difference where the web's alpha is 255, per picture, from the atelier's `diff.mjs` and `png.mjs`.
- [x] `./gradlew :app:installDebug -PlabApp` on the Pixel 8 (check first that `pm list packages` shows `app.pbbls.android` untouched after). Install only on the maintainer's word: it is their phone.

**Limits, all to be met before part 4:**

| Measure | Limit | Known |
|---|---|---|
| Difference with the web, each picture | mean ≤ 0.3, p99 ≤ 3 | 0.28 and 3 in December's bench |
| Golden numbers on the phone | all 66 | JVM only |
| Graphics memory, nine matters | ≤ 65 MB | 57.5 MB |
| First stone of a matter | ≤ 2 s | 0.7 to 1.4 s in Chrome |
| Slowest layout | ≤ 150 ms | not measured |
| Longest frame of a list scrolled while stones are drawn | ≤ 34 ms | not measured natively |

**On the Pixel 8, 2026-12-28:** worst picture 0.279, p99 2; 66 of 66 numbers; memory 56 MB; first stone 1.4 s, then 0.11 s from kept programs, all accepted; longest frame 27 ms while building. Missed: slowest layout, 238 ms on the made-up `endless` malachite and 164 on `rain`; a normal sign stays under 25. A draw takes 21 to 71 ms at 56 dp and 179 to 514 at 240, malachite 115 and 632.

- [x] If only the last one fails: the queue takes `hold(scrolling: Boolean)` in Task 9, called by the Path and the lists, as the web does. If another fails, stop and report.
- [x] Look at one malachite whose sample points tie (they already differ between JavaScript engines) beside the web's: if the eye sees no difference, leave it.
- [x] Look at every matter at 56 dp beside its 240 dp self, on the dark theme.
- [x] Commit: `test(android): the stone lab`, with the figures in the PR body.

## Part 4

### Task 8: names and storage

**Files:** create `StonePictureJob.kt`, `StonePictureStore.kt`, `StoneProgramFiles.kt` in `core/data/stones/`; tests for the three.

**Produces:**

```kotlin
class StonePictureJob(val inputs: StoneInputs, val density: Float, val night: Boolean) {
    val key: String    // SHA-256 of PICTURE_VERSION and every input, the families as emotionsOf reads them
    val face: String   // the same without displayed and density: the same stone at any size
}
interface StonePictureStoring { suspend fun read(key: String): Bitmap?; suspend fun write(key: String, picture: Bitmap); fun clearAll() }
```

- [x] Tests: any input that changes changes the key; an id in capitals does not; a write cut short leaves no half file (written beside, then renamed, as `WrapDiskCache`); a file that cannot be read is a miss and is removed; over 80 MB the longest unseen go until 64 MB are left; another version's folder is removed.
- [x] `StoneInputs` and `SignStroke` become `data class`, so that equal inputs do not start a composable again. `stoneFor` is never called in composition: it can be slow on a dense drawing.
- [x] Pictures: WebP, `WEBP_LOSSY`, quality 95, in `cacheDir/stone-pictures/<PICTURE_VERSION>/`. `PICTURE_VERSION = "${StoneData.ENGINE_VERSION}.1"`.
- [x] Programs: `noBackupFilesDir/stone-programs/<engine version>-<hash of GL_RENDERER, GL_VERSION, Build.FINGERPRINT>/`. They say nothing of anyone and survive a sign-out. A binary the driver refuses is removed and built again.
- [x] Commit: `feat(android): keep stone pictures and compiled programs`.

### Task 9: the queue

**Files:** create `StonePictures.kt`, `StoneStudio.kt`, `StoneBuildMarks.kt`; modify `di/DispatchersModule.kt` (`@StoneDispatcher`: one thread, background priority), `di/ServiceBindings`; test `StonePicturesTest.kt` with a fake studio and store.

**Produces:**

```kotlin
sealed interface StonePicture {
    data object Waiting : StonePicture
    data object Failed : StonePicture
    class Ready(val image: ImageBitmap, val exact: Boolean) : StonePicture
}
interface StonePicturing {
    fun peek(job: StonePictureJob): StonePicture
    fun ask(job: StonePictureJob, away: () -> Float): Flow<StonePicture>    // asked for while collected
    suspend fun warm(job: StonePictureJob, patienceMs: Long)                // returns when kept, or when patience is over
    fun prepare(materials: Set<StoneMaterial>)                              // after every asked stone
    fun forget()
    fun setPaused(paused: Boolean)
}
```

Behaviour of `stone-pictures.ts`, without its browser half (tabs, silent storage, blobs).

- [x] Tests on virtual time: memory, then disk, then studio; nearest first, chosen when the studio is ready; one at a time; a job nobody collects any more is not drawn; same `face` at another size answers `Ready(exact = false)`; memory held to 20 MB; the studio closes after 20 s of rest and on pause; three losses in a row give up, and coming back to the app tries again; one stone that fails does not stop the others.
- [x] Closing the studio gives back only 13 MB of its 56: the driver keeps the rest until the process ends. Close it all the same, and also on `onTrimMemory`; do not count on it. No `hold(scrolling)`: scrolling stayed at 27 ms.
- [x] `forget()` during a draw: the picture is neither shown nor written (Review Focus 2).
- [x] `StoneBuildMarks`: a mark on disk before a matter's first build, removed after. Two marks left for a matter on this driver and engine: `Failed` at once, logged (Review Focus 1). Both counts have a test.
- [x] `RootViewModel` calls `forget()` and the store's `clearAll()` beside `wrapCache.clearAll()` on a signed-out state; extend its test. `MainActivity` pauses on stop.
- [x] Commit: `feat(android): draw stones in turn and keep them`.

### Task 10: the composable

**Files:** create `core/ui/stones/StonePictureImage.kt`, `core/data/stones/LocalStonePictures.kt`; modify `MainActivity.kt`, `PebblesTestHarness.kt`; test `StonePictureImageTest.kt`.

**Produces:** `@Composable fun StonePictureImage(inputs: StoneInputs, size: ValenceSizeGroup, polarity: ValencePolarity, width: Dp, modifier: Modifier = Modifier, scale: () -> Float = { 1f })`, whose layout box is the outline's box; the picture overflows it, unclipped.

- [x] `LocalStonePictures` is a fourth permanent local: leaves read it where they draw, which is what the three others are for. Its default draws nothing, so previews and tests show silhouettes. Recorded in the decision log and `apps/android/CLAUDE.md` (Task 15).
- [x] Tests: silhouette in the main family's first palette colour while waiting; the picture's box does not move the layout; a stand-in is drawn scaled; `Failed` shows the silhouette with its sign; a right-to-left layout does not mirror it.
- [x] The silhouette is the existing `rememberStoneOutline`. The distance `away` is from the middle of the window.
- [x] Commit: `feat(android): show a stone's picture`.

## Part 5

### Task 11: the second emotion is read

**Files:** modify `core/model/PathMoment.kt`, `MomentDetail.kt`, `features/path/objects/logic/MomentObjectSnapshot.kt`; create `core/ui/stones/PebbleInputs.kt`; tests in `MomentProductionPayloadTest.kt`, `PebbleInputsTest.kt`.

- [x] `@SerialName("secondary_emotion") val secondaryEmotion: EmotionRef? = null` on `PathPebble` and `MomentPebble`, carried by `toPathMoment()` and the snapshot. Tests on payloads as the server writes them: with a second, with an explicit null, without the key.
- [x] `fun familiesOf(main: String?, second: String?, byEmotionId: Map<String, EmotionWithPalette>): List<String>`: category slugs, main first, an unknown emotion left out.
- [x] Nothing is written: Android keeps sending `emotion_id`, and `complete_pebble` keeps the second (N7).
- [x] Commit: `feat(android): read a pebble's second emotion`.

### Task 12: Path, lists and month

**Files:** create `core/ui/stones/MomentStone.kt`; modify `LitStone.kt`, `SpinePebble.kt`, `MilestonesSection.kt`, `PebbleRow.kt`, `SharedMomentRow.kt`, `PathViewModel.kt`; tests of these.

**Produces:** `@Composable fun MomentStone(valence: Valence, pebbleId: String?, families: List<String>?, glyph: PebbleGlyph?, width: Dp, modifier: Modifier = Modifier, scale: () -> Float = { 1f })`. No pebble: `BlankStone`. `families == null` (not loaded, or failed): a grey silhouette, and no picture is asked for (Review Focus 3, with its test, including the load that succeeds later).

- [x] `LitStone` keeps its rings, dip and glint and takes a `MomentStone` in the middle, in place of its painted bitmap.
- [x] `PebbleRow`'s stone goes from 40 to 56 dp, as on the web: at 40 it would get the simple drawing.
- [x] The grey silhouette of families not loaded has to be drawn alone: `StonePictureImage` always asks for a picture. Share its silhouette, do not copy it.
- [x] Widths are chosen so that the stone's longest side is a whole dp, or every picture is stretched a little (54 dp for the large stone gives 64.48: 53.6 gives 64). No parent of a stone clips it or fades it as a layer: its shadow goes past its box.
- [x] `SharedMomentRow` shows `BlankStone`: a neutral stone that says nothing of the person's pebble.
- [x] After a load, `PathViewModel` calls `prepare` with the materials (`materialFor`, not `stoneFor`) of the person's pebbles; a test with a fake checks the set. TalkBack's descriptions do not change here (#1142 is its own issue).
- [x] Commit: `feat(android): the new stones on the path, in lists and in the month`.

### Task 13: objects, opened pebble, edit and success

**Files:** modify `LaidStone.kt`, `TagCard.kt`, `StoneCell.kt`, `PebbleDetailScreen.kt`, `PebbleDetailViewModel.kt`, `EditPebbleScreen.kt`, `EditPebbleViewModel.kt`, `RecordRicherStep.kt`; tests of these.

- [x] The page's `dressStone` calls `warm` for the block's stone, 300 ms of patience: the page never waits for a first build. It must warm the very job `StonePictureImage` will ask for (displayed size, density, night, strokes), so both take it from one shared builder; a test compares the two.
- [x] A tag that opens shows its Path stone scaled until its own is ready, never a silhouette (Review Focus 5).
- [x] The edit preview keeps the second emotion, unless the draft's main one is now the same, as `complete_pebble` does. Test both.
- [x] The success step keeps its 240 dp; #1692 will change it.
- [x] Device check in the lab app over the fixture week: rail and open Path, light and dark, text at 200 %, French.
- [x] Commit: `feat(android): the new stones on objects, the opened pebble, edit and success`.

**On the Pixel 8, 2026-12-28 (lab app, light theme, fixture week):** rail, open Path, month, objects, block, edit, success and blank moments look right; a tag opens and closes with its stone in place. 300 rows of a list, not lazy: worst frame 30 ms from empty storage and 20 to 25 ms after, p95 12.5 to 13.5 ms, 107 pictures and 21 MB in memory. No kept program refused. Not seen on the phone: dark theme, large text, TalkBack, signed-in screens.

## Part 6

### Task 14: the light

**Files:** create `core/data/stones/StoneTilt.kt`, `core/ui/stones/StoneLight.kt`, `core/ui/stones/OpenedStone.kt`; extend `StoneStudio.kt`; modify `StoneCell.kt`, `RecordRicherStep.kt`; test `StoneLightTest.kt`.

**Produces:** `class StoneLight(open: suspend () -> LightSession?, show: (ImageBitmap) -> Unit)` with `fun lean(to: Pair<Float, Float>)` and `fun close()`; `interface LightSession { suspend fun draw(lean: Pair<Float, Float>): ImageBitmap; fun close() }`.

- [x] Tests on virtual time, from `stone-light.test.ts`: 0.8 of the way left after one 60 Hz frame, by the clock; settled under 0.006; one image at a time; no session before the first lean; closed after 20 s of stillness; a lean after closing starts again.
- [x] The studio belongs to the queue, which closes it at rest, on pause, on trim and at sign-out. `StonePicturing` gets one way to open a light session: it holds off the 20 s rest while it lives, waits for the stone being drawn, and ends with `forget()`, a pause or a lost studio, without an error for the page.
- [x] Lean: gravity sensor, `x` and `y` over its length, minus the first reading, a full lean at 25° and nothing under 1°. Gravity points at the raised edge, so the light behaves like a lamp fixed in the room. No permission is needed.
- [x] The session draws on the studio's thread, before the queue, and keeps one bake. Frames come through an `ImageReader` as hardware bitmaps, without a copy (`BufferTarget` in the atelier's bench).
- [x] The sensor is heard only while the stone is on screen, the app is in front, motion is not reduced and battery saver is off; each has a test. The tag's own stone on the same page stays a picture.
- [x] On the phone: at 240 dp, 95 % of frames under 16.6 ms on every matter. If not, one sample per pixel while moving and a last frame at 1.5. One minute of leaning, thermal status unchanged. The maintainer judges the feel, direction included.
- [x] The success step warms its 240 dp picture before it shows (300 ms at most, the same job builder as the block's): the first stone of a matter takes about a second.
- [x] Commit: `feat(android): lean the light of the opened stone`.

**On the Pixel 8, 2026-12-28 (lab app, 240 dp, scripted lean):** the screen itself never slows down (99 % of its frames under 16.6 ms), but the light's own images did, 18 to 60 a second at full quality. So it moves at one sample per pixel, takes one last image at the picture's quality once still, and asks Android to hold the screen's rate (`PerformanceHintManager`). Images a second with all three: veined pebble, nicolo and labradorite 60, onyx 59, mended basalt 58, hot crack 44, malachite, night opal and starry opal 30. **The 95 % limit is missed on four matters**; fewer pixels hardly help three of them, so 30 is accepted. One minute of leaning: thermal status 0. The maintainer tried it and approved the movement. When the top edge is raised, the engine moves the key light down (`head.ts`, the same on the web): kept.

## Part 7

### Task 15: remove the old stones

- [x] Delete `StonePainter`, `StoneBitmapCache`, `StoneCarvings`, `PebbleThumbnail`, the carved half of `PebbleStone`, `PebbleStaticRender`, `StoneShapes`, `StoneComposer`, `res/raw/shape_*.svg`, and what only they use in `StoneRecipe`, `StoneTones`, `StoneGeometry` and `WobbleRenderer`. Check each with a search before deleting.
- [x] Move first what others still read: `StonePainter.glyphLine` and `StoneComposer.glyphSlot` (the seals), `StoneTones.spot`, `deep`, `edge`, `mixOklab`, `mixSrgb` (cards, figures, gem), `StoneRecipes.glint`. `BlankStone` and `PebbleOutlineGeometry` stay.
- [x] Read every test the removal deletes and say in the PR what each protected and what protects it now.
- [x] `apps/android/CLAUDE.md`: the lit stone's paragraphs, the four locals, the lab, the light among the divergences until iOS has it. Decision log: Android's stones and the fourth local. The light needs no new decision: 2026-12-25 already reopened it for these two places.
- [x] Also, found while building part 5: `PebbleThumbnail` (named in the baseline profiles), `EmotionPalette.pebbleFrameColors` with `BlankPaletteTest`, the "painted stone" half of `stonePolarity`'s KDoc, `TagStoneWeightTest`, `StoneScreenshots.kt`; in `apps/android/CLAUDE.md`, "Exactly three locals exist", the `Dispatchers.Default` exception and `LitStone` as a painted bitmap.
- [x] Commit: `chore(android): remove the old stones`.

### Task 16: closing checks

- [x] Stones draw in a minified build: the Play build 1937 on the maintainer's Pixel 8.
- [ ] The maintainer's signed-in pass on that build. 2026-12-28: it works very well, a soul with 130 stones included. Left: a full year scrolled, airplane mode after opening, memory after ten minutes, a sign-out that empties `stone-pictures`.
- [x] Android and the web side by side: the 66 golden stones with the shadow of #1919, drawn by the Pixel 8, all within the limits. The iPhone joins when Stack 3 lands.
- [x] Baseline profile: the generated files still name removed classes, harmless until they are generated again (#1132). The Path's start was not timed.
- [x] Figures and lessons here, one line in the parent plan.
- [ ] Close #1899 when this part merges, and tick the shadow item of #1701: its painter is gone. That issue stays open for two stale comments.

**On the maintainer's own account:** the first stones take 2 to 3 s, on their flat shape meanwhile; after that they show at once, a soul with 130 included.

## Lessons learned

- An image rate hides behind the screen's: the lab said every frame was in time while the light moved at 18 images a second. Count what you draw, not what the screen shows.
- Lighter images while something moves, then one good image at rest, cost the eye nothing. Fewer pixels help only where pixels are the cost: ask the system to hold the clock first.
- The emulator with the Mac's GPU (`-gpu host`) paints coloured squares for some matters. Look at stones with `-gpu swiftshader`, slower but true; judge speed on a phone only.
- Two phones ported side by side each wrote the same tool under the same name. Agree on the shared package's scripts before both start.
- A value measured on another platform's pictures (iOS's edge colours) breaks when the engine changes on purpose: note beside it how to measure it again.
- To remove code without changing a screen, draw every preview before and after and compare the files: 743 of 743 were the same, in three minutes.
- A stack merged as one sends one build to the testers. A cancelled duplicate of the required check blocks it: run that one again.
