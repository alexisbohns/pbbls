# The stone ceremonies (Stack 5) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** At the end of the record flow a new stone is born in the hand (dawn, ember, breath, the break, quartz growing, silence), then goes to its day, on web, iOS and Android.

**Architecture:** `@pbbls/stones` already describes ten births and says which one a pebble gets. Part 1 turns them into something the phones can receive: shaders, numbers, the clock. Each surface then plays the same three acts, with the birth in the place of the old carving. Each surface already has an engine session that draws one live stone (the light of the opened pebble); a birth is the same session, led by the clock instead of the tilt.

**Tech Stack:** TypeScript, WebGL2 in a worker, React (web); Metal, SwiftUI, Core Haptics (iOS 17); OpenGL ES 3, Compose, `Vibrator` (Android, minSdk 33).

**Spec:** `docs/superpowers/specs/2026-11-26-stone-reveal-ceremony-design.md` (the three acts, called "the ceremony spec" below) and N10, N12 of `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md`. Where they differ from D1 to D10 below, this plan amends them. Issues: #1693 (web), #1692 (Android), #1939 (iOS; #1691 is closed).

## The stack

| Part | Branch | PR title | Seen by people |
|---|---|---|---|
| 1a · Tasks 1–2 | `feat/1939-stone-births-core` | `feat(core): the births of a stone` | no |
| 1b · Tasks 3–4 | `feat/1939-stone-births-engines-ios` | `feat(core): the births of a stone, on both phones` | no |
| 2 · Tasks 5–7 | `feat/1939-stone-birth-ios` | `feat(ios): a stone is born at the end of the record flow` | yes |
| 3 · Tasks 8–11 | `feat/1692-stone-ceremony-android` | `feat(android): the stone ceremony` | yes |
| 4 · Tasks 12–14 | `feat/1693-stone-ceremony-web` | `feat(web): the stone ceremony` | yes |

Part 1 comes first, in two: 1a stays inside the package and writes nothing in an app; 1b writes the generated files of iOS and Android and moves the engine's version. iOS follows, because its three acts exist and only the middle changes: it is the reference. Android and web each need only Part 1 and the timeline iOS settles; they can run side by side. Every merge to `main` puts the web online and, when it touches a phone's folder, ships TestFlight or Play internal. Each needs the maintainer's own yes.

## What is already known

Tried on 2026-12-29, outside the repository, on the second look of the stones:

- **23 pairs of a stone and a birth can happen**, listed in Task 2. All 23 draw with today's stones. No birth had been drawn with the second look before: the blog plays the first look, from a frozen copy.
- **The last frame is the stone at rest.** At equal size and samples, the 16 pairs measured differ from it by 0.03 level in 255 at most on average, and 1 at worst. So the kept picture can take over unseen.
- **All 23 compile for the iPhone** through today's generator, unchanged: `uK`, `uT` and the textures of the stone before the tool are already in the uniform table. They would add 2.0 MB; the nine materials weigh 0.7 MB.
- **A frame of a birth costs 0.9 to 1.6 times a frame of the light** on the Mac, the break the most. On the phones the light alone gives 60 images a second for most materials, 39 (iPhone 15) and 30 (Pixel 8) for the night opal. Task 4 measures the births in the apps' own engines before any screen is written.
- **On the Pixel 8, in Chrome** (WebGL, screen at 60 Hz, page of births, 2026-12-29), 26 births played: 60 images a second, worst gap 33 ms, for all but the night opal; the same in the dark theme (4 tried) and with 22 strokes. The large night opal gave 45 at the screen's 2.6 density, 54 at 2.2, 58 to 60 at 2: it is drawn at 2 while it moves and at full density on its last frame. The first preparation took 0.1 to 3.1 s, 5.6 s for the night opal, then 0.1 to 0.3 s.
- **On an iPhone XR** (A12, 2018, iOS 18.7.7, Safari, density 2, 2026-12-29), the same 26, one after the other: 53 to 60 images a second for onyx, nicolo, labradorite, mended basalt, hot crack and veined pebble; 45 to 50 for the starry opal; 28 to 42 for malachite; 19 to 22 for the night opal, under the bar of 30 at every size. First preparation 0.1 to 10 s. The phone warmed up during the series, so the later figures are pessimistic (the large night opal was the third played: its 22 stands). Redone on a rested phone, the large night opal gives 23 at density 2 (twice) and a steady 30, worst gap 45 ms, at 1.5 (once): so heat is not the cause, and 1.5 while it moves just reaches the bar. The exact 30 may be Safari's own ceiling in Low Power Mode, not checked. Densities under 1.5 and malachite at rest were not measured. Task 4 settles it in the app's own engine, which may differ from Safari: the density while moving goes down until the phone holds 30, never the last frame. The iPhone 15 has not been tried.
- **Two traps found there.** The clock must start only once images come at their pace: started right after the preparation, it lost the first seconds of the film. And the preparation must also draw the stone at rest a birth settles into, or the quartz stops 0.8 s near its end.
- **The births no longer need their room.** They used to darken or tint the whole screen. Drawn on a fixed background, both themes, all 16 pairs that did so still read well: the light plays on the stone alone.
- The web's success step has no week row, and its stone has no act at all: it springs in.

## What this moment is

The maintainer, 2026-12-29: **a celebration, ritual and a little sacred. It is never rushed.** The sign is cut at a constant speed, not in a constant time: three strokes take about a second, twenty-two about six. Haptics follow the tool, and foley may too. When a decision below is unclear, the slower and calmer answer is the right one.

## Decisions this plan takes

- **D1. The birth takes the carving's place.** Act 1 is: the stone is set down as the birth's first frame, contact, the birth plays from contact, then the name, the karma line and Continue. Act 2 does not change.
- **D2. The tool keeps one pace, and never stops.** It cuts stroke after stroke, in the order they were drawn, at 2.6 halves of the drawing a second (`half` in `sign.ts`). Between two strokes it only eases, to 0.6 of its pace at the slowest, and each joint costs 0.07 s. Each point of the cut opens over 0.1 s on either side, so that a stroke ends while the next begins. Tried first with the tool lifted for 0.16 s between strokes: the maintainer read it as the app lagging. Three large strokes take 2.2 s, twenty-two 4.9 s, the longest sign of the library 5.6 s. A personal sign that would take over 9 s is cut faster, to last 9 s.
- **D2b. The film waits for the tool.** A birth is no longer a fixed duration: it is a part before the cut, the cut, and a part after it, each with its seconds (Task 2). Its progress follows one smooth curve through them, so the light never changes speed at once. Nothing that follows the cut starts before the last stroke. A whole birth lasts about 5 to 11 s.
- **D3. Nothing hurries the birth.** Continue appears when it is over. A tap on the stone or beside it does nothing until then, so that a stray finger cannot spoil it: this amends the ceremony spec, where a tap skipped. The close button works at any time, and the pebble is already saved.
- **D4. The background never changes.** It keeps the colour of the theme from the first image to the last (the maintainer, 2026-12-29: darkening it is ugly, and it must never go to the opposite of the mode). The light, the night and the embers stay on the stone and in its own shadow. `film.room` and `film.sky` leave the package; the blog keeps its frozen copy.
- **D4b. Neither does the stone.** It keeps its own colour and its own light while it is cut (the maintainer, 2026-12-29).
  - **No light passes over it:** no ray, no band, no golden shimmer, no burst at the end. All of it was tried and refused.
  - **The sign is cut straight into its final texture.** No passing colour, gold or white, that turns into the texture later. The three dawns share this one cut and differ only by their time; at the end the light leans once, as when the phone tilts, and the stone answers with its own matter. The embers keep their heat, which cools into the texture.
  - **The tool makes dust on every stone**, whatever the birth: some with and some without made no sense (the maintainer). It falls just under the strokes already cut, spreads as they age, lies in clumps with bare patches, never covers more than 0.6, and veils the sign as much as the stone. One breath clears it all: the cloud in the air rides on the front that clears the stone, never with a start of its own, or the eye sees two clouds. It is thinner on a dark stone (× 0.62), on a happy one (× 0.72, so that the cut keeps its colours), and less white on the dark theme.
  - **Four births are left to draw:** the plain cut (the three dawns, the two breaths, silence: one shader, their own seconds), the ember (long and short), the quartz, the gold. The ten names stay, for the clock and the rule.
  - **The break uncovers what was inside** (the birth called "La brisure", *the break*, once "gold mending"; the matter takes the colour of one of the moment's emotions, so it is often not gold). A crack runs, then the crust comes away in shards from the crack outward, and the matter is already there, whole. The stone never moves and nothing is poured, drawn or mended. Then the tool cuts the sign like any other. Refused: the wound filling as it opens, a gold line drawn afterwards, gold running into a closed crack, and a sign with its own clock. The film adds no data of its own to the basalt's layout.
- **D5. A birth lost is worse than a short wait, and a long wait is worse than both.** It is prepared as soon as the valence and the emotions are known. If its first frame is not ready 3 s after the success step opens (1.5 s today), or if a frame fails, the finished stone is shown and the acts go on: that is today's ceremony on iOS.
- **D6. Reduced motion and low power play no birth.** The stone fades in finished, as the ceremony spec says.
- **D7. The light follows the phone at the pause** (N10), or the pointer on the web, with the existing light and its limits. On Continue the kept picture takes its place before the flight.
- **D8. What the phones need is generated, never copied by hand:** which birth, its clock and its lean come from the package.
- **D9. The haptics follow the tool:** thud and echo at contact, one fine grain from the first stroke to the last, lighter where the tool turns from one stroke to the next, then one tap. The break adds the break, then a light tap per shard. The web has no haptics.
- **D9b. Foley uses the same score.** The strokes, the tool's pressure and the beats are one list of timed events, played by the haptics today and by sounds as soon as they exist: the stone set down, the tool in the stone, the last tap, the breath, the break. Task 7 leaves the place for it. The sounds are a task of their own, after the maintainer has judged the trial on the page of births; they will be recorded or licensed, will follow the phone's silent switch and the app's own setting, and stay silent on a quiet pebble.
- **D10. The web gets the week row**, so that its stone has a day to go to.

## Approved by the maintainer

2026-12-29, on the page of births, with the signs of the library and the tool at its normal pace (2.6): **every birth**, those of the strongest hard moments included. So the rule keeps its births for them, played as the spec's quiet pebble: no haptics, no sound, one ripple, the calm sentence. Seen on a screen, not yet inside an app on a phone (Task 4).

## Global Constraints

- A birth is changed in `packages/stones` only. Generated files are never edited: `npm run generate --workspace=@pbbls/stones`.
- The stones at rest do not move: `golden/stones.json` never changes in this stack. No frame of a birth is kept, so births stay out of `ENGINE_VERSION`: what describes them lives in `src/reveal*.ts` and `src/reveals/`, which `scripts/outputs.ts` leaves out. Task 3 alone touches `renderer.ts`, and so changes the version once: every kept picture is drawn again once, the same. Nothing after Task 3 may change it.
- `apps/web/lib/blog/exhibitions/first-look` is a frozen copy: never import it, never change it.
- Contact: 0.28 s for a highlight, 0.32 s neutral, 0.42 s lowlight. Quiet: contact and texts 1.25 times slower, the tool at its one pace.
- Hero widths 122 / 158 / 168, landing widths 24 / 28 / 34 (points, dp, CSS px).
- A birth is drawn at `extent` 1.9 and one sample per pixel. It is led by the clock: a slow phone drops images, never time.
- Haptic events are at least 25 ms apart. ~~A quiet pebble has none at all, Continue included.~~ Every pebble is felt, the hard ones too (2026-12-30, below).
- Every animation is finite. At the pause nothing runs but the light, under its own rules. The birth's textures are given back at the pause.
- iOS 17 only, Swift Testing, no `if #available`. Android: strings in both languages. Web: static class names, `prefers-reduced-motion`.
- No new wording but Continue on the web, which exists on the phones: « Continuer ».
- No new permission, no new kind of data. PR bodies say `Data safety: no change`.

## Review Focus

1. **The app is left in the middle of a birth.** iOS refuses the graphics work, Android drops the surface, a tab is hidden. On return the stone is finished, at the pause, never frozen halfway or black. Tasks 6, 10 and 13, `leftMidBirth`.
2. **A pebble with no sign.** The birth plays, no cut and no ticks, and nothing waits for them. Task 2, `noSign`; Task 7, `noSignNoTicks`.
3. **The reload after the save failed** (web), so the pebble has no sign or no id yet. No birth: it would be another stone than the one kept. The finished stone, as today. Task 13, `notReloaded`.
4. **Two taps in a row, or Continue at the very moment the birth ends.** Act 2 starts once, and the flight starts from the kept picture. Tasks 6, 10 and 13, `doubleTap`.
5. **The theme changes, or the phone turns or folds, during the birth.** It goes to the pause; the stone is drawn for the new theme. Tasks 6 and 10, `themeMidBirth`.

---

## Part 1 · The births, ready for the phones

### Task 1: The 23 births, as approved

**Files:** Create `packages/stones/scripts/births-page.ts`. Modify `scripts/render-golden.ts` (option `births`), `CLAUDE.md` (the commands table).

**Produces:** `npm run golden:pictures --workspace=@pbbls/stones -- <folder> births`: two sheets, light and dark theme, one line per golden birth, in twelve moments of its own clock, from contact to the stone at rest.

- [x] **Step 1:** Write the page on the model of `signs-page.ts`, with the cells filled by the theme's own background and the stone at 150 px.
- [x] **Step 2:** Draw the sheets and compare them with the approved page: same births, no more to decide.
- [x] **Step 3:** Commit: `feat(core): draw the births to look at them`.

### Task 2: One description of a birth, with its clock

**Files:** Create `src/reveal-birth.ts`, `src/reveal-birth.test.ts` (left out of the version by `APART`, in `scripts/outputs.ts`). Modify `src/reveals/types.ts` (`RevealFilm.course` replaces `duration`), the six reveal files, `src/reveal.ts` (`revealRoom` goes, with `room` and `sky`; `playReveal` goes too: nobody calls it, and each surface plays by its own clock), `src/index.ts`, `scripts/write-golden.ts`. Create `scripts/golden-births.ts`, `golden/births.json`.

**Produces:**

```ts
/** A birth's own part of the clock. Steps are [progress reached, seconds]. */
export interface Course {
  before: ReadonlyArray<readonly [number, number]>
  /** The progress the film spends while the tool works. */
  cut: readonly [number, number]
  after: ReadonlyArray<readonly [number, number]>
  /** The embers: progress follows the tool itself, since each point cools from the moment it is cut. */
  tied?: boolean
  /** The break only: progress of the break. */
  shocks?: readonly number[]
}
export interface Stroke { at: number; lasts: number; from: number; to: number }
export interface BirthClock {
  strokes: readonly Stroke[]
  /** Seconds from contact: the first touch of the tool, its last, the end. */
  begins: number
  closes: number
  ends: number
  shocks: readonly number[]
  /** How far ahead and behind the tool the cut opens, as a share of the sign: the shaders' `uSoft`. */
  soft: number
  /** The tool's speed over its pace, 200 samples from `begins` to `closes`: what haptics and sounds follow. */
  pressure: readonly number[]
}
/** Halves of the drawing a second; seconds a joint costs; how far it is felt, in halves; seconds a point takes to open; the longest cut. */
export const TOOL = { pace: 2.6, ease: 0.07, near: 0.2, soft: 0.1, longest: 9 }
export function clockOf(course: Course, sign: Sign | null): BirthClock
/** The film's progress, and how much of the sign is cut (0 to 1), at `seconds` from contact. */
export function instantOf(course: Course, clock: BirthClock, seconds: number): { progress: number; cut: number }
export function birthOf(inputs: PebbleInputs): { id: RevealId; material: MaterialId; film: RevealFilm }
```

The shaders take the cut from two new uniforms, `uCut` and `uSoft`, instead of working it out from `uK`: that is what frees the tool from the film. A sign cut whole is `uCut` 1, the value of every stone at rest.

The courses, approved on the page of births:

| Birth | before | cut | after |
|---|---|---|---|
| long-dawn | 0.10 in 1.1 s | 0.10–0.50 | 0.84 in 1.8 s, 1 in 0.9 s |
| dawn | 0.10 in 0.9 s | 0.10–0.50 | 0.84 in 1.8 s, 1 in 0.9 s |
| ember, tied | 0.06 in 0.7 s | 0.06–0.48 | 0.88 in 2.2 s, 1 in 0.6 s |
| breath | 0.10 in 0.7 s | 0.10–0.50 | 0.84 in 1.8 s, 1 in 0.9 s |
| short-dawn | 0.10 in 0.7 s | 0.10–0.50 | 0.84 in 1.5 s, 1 in 0.6 s |
| short-ember, tied | 0.078 in 0.6 s | 0.078–0.40 | 0.90 in 1.8 s, 1 in 0.4 s |
| short-breath | 0.10 in 0.6 s | 0.10–0.50 | 0.84 in 1.5 s, 1 in 0.6 s |
| silence | 0.10 in 0.9 s | 0.10–0.50 | 0.84 in 1.7 s, 1 in 0.7 s |
| quartz-growing | 0.795 in 3.2 s | 0.795–0.885 | 0.98 in 1.7 s, 1 in 0.6 s |
| break; shocks 0.18 | 0.16 in 0.9 s, 0.195 in 0.5 s, 0.335 in 1.8 s, 0.66 in 0.9 s | 0.66–0.80 | 0.96 in 1.7 s, 1 in 0.6 s |

- [x] **Step 1: Tests.** `the 23 pairs`: over every valence, size and one or two families, the set of `material~birth` equals the list below. `noSign`: `birthOf` answers for a pebble without strokes. `onePace`: for every sign of the library, away from the joints the tool goes at 2.6 halves a second, whatever the birth. `neverStops`: between `begins` and `closes`, no sample of the pressure is under 0.4 (very short strokes keep the tool near a joint), and two images 1/60 s apart never show the same cut. `threeAndTwentyTwo`: 2.2 s and 4.7 s, within 0.05, on two drawings kept with the golden births. `veryLongSign`: 9 s, no more. `oneDust`: the light of each of the 23 pairs calls the shared dust once, and their `above` the shared cloud, both on the same breath. `noGoingBack`: progress and cut never go down, and both are 1 at the end. `noSign`'s clock has no stroke, and the film goes from before to after without a stop.

  The pairs: hot-crack ember; labradorite breath, ember, short-ember, silence; malachite breath, long-dawn, short-breath, short-dawn; mended-basalt ember, break, short-ember, silence; nicolo breath, short-breath; night-opal dawn, silence; onyx long-dawn, short-dawn; starry-opal dawn, short-dawn; veined-pebble quartz-growing, short-breath.
- [x] **Step 2:** Run `npm run test --workspace=@pbbls/stones`. Expected: FAIL, `birthOf` not defined.
- [x] **Step 3:** Rename the birth `gold-mending` to `break`, its file and its functions with it (the blog's frozen copy keeps the old name). Implement `uCut` and `uSoft` in the reveals' common code and the six reveal files, then the clock.
- [x] **Step 4:** `golden/births.json`: for the 23 pairs, inputs, birth, the clock. The layout numbers of a birth are its stone's.
- [x] **Step 5:** Tests pass; `golden/stones.json` and `src/version.ts` have no diff. Commit: `feat(core): say what a birth is made of`.

### Task 3: The births reach the phones

**Files:** Modify `src/reveals/wrap.ts`, `src/reveals/short.ts`, `src/renderer.ts`, `scripts/ios/metal.ts`, `scripts/ios/entry.ts`, `scripts/android-outputs.ts`, `scripts/outputs.ts`. Tests: `metal.test.ts`, `entry.test.ts`, `android-outputs.test.ts`.

**Produces, for iOS:** `Shaders/births-<material>.metal`, with a function `<material>_<shader>_light` per material and shader (`cut`, `ember`, `short_ember`, `quartz_growing`, `break`), and `_bake` only where it differs from the material's. In `layout.js`:

```ts
interface Job { inputs: PebbleInputs; density: number; night: boolean; birth?: boolean }
interface BirthPlan extends Plan {
  birth: RevealId
  clock: BirthClock
  course: Course
  /** Bytes of `uK`, `uCut` and `uT` in the light pass's uniforms; the lean stays at `leanOffset`. */
  progressOffset: number
  cutOffset: number
  timeOffset: number
  /** Where the dissolve into the resting stone starts; null when the birth ends on it. */
  settleFrom: number | null
}
```

The passes gain `blank-matter`, `blank-right`, `blank-left`, `blank-up`, `blank-down`, `blank-geometry`: the same with `uBlank` 1.

**Produces, for Android:** assets `<material>~<birth>.light.frag` (and `.bake.frag` where it differs), and `births.json`: per birth the course and the settle, and the lean as 65 samples.

- [x] **Step 1: Share what is the same.** Only the break and quartz growing bake differently. The plain cut is one shader for six births: write it once per material, not once per birth. Give a birth whose bake is the material's `bakeAs: concept.id`, and key the bake program on it. Test: exactly two births have a bake of their own. The web saves a program build too.
- [x] **Step 2: Tests.** `metal.test.ts`: one light function per material and shader (the plain cut counts once), 2 bakes, and `night_opal_cut_light` declares the three `…0` textures. `entry.test.ts`: on the 23 golden births, the bytes equal the web renderer's, as it does for stones, at progress 0, 0.5 and 1; a job without `birth` gives the bytes of today.
- [x] **Step 3:** Implement, `npm run generate`, `npm run check`. In `renderer.ts`, a birth without a sign also bakes the stone before the tool when its bake is its own (the break, the quartz): today it does so only when there is a sign, and the crack would be open from the first image. Compile the Metal: `xcodebuild … build` on the private simulator.
- [x] **Step 4:** Weigh the library: at most 2.0 MB more. Note the figure here. **+0.8 MB** (710 to 1,516 KB, 2026-12-29).
- [x] **Step 5:** Commit: `feat(core): send the births to the phones`.

### Task 4: The births on the two phones, before any screen

**Files:** iOS: Modify `Engine/StoneScript.swift`, `StoneLayouts.swift`, `StonePainter.swift`, `StoneEngine.swift`. Android: Modify `core/data/stones/StoneRenderer.kt`, `StoneStudio.kt`, `StoneFrames.kt`; create `core/common/stones/StoneBirths.kt`. Tests beside them.

**Produces, iOS:**

```swift
struct StoneBirthFilm: Equatable, Sendable { let id: String; let clock: StoneBirthClock }
struct StoneBirthStroke: Equatable, Sendable { let at: Double; let lasts: Double }
struct StoneBirthClock: Equatable, Sendable { let strokes: [StoneBirthStroke]; let begins, closes, ends: Double; let shocks: [Double]; let pressure: [Double] }

@MainActor protocol StoneBirthSession: AnyObject {
    var film: StoneBirthFilm { get }
    /// One at a time. Throws when the birth is over: it failed, or the engine was closed.
    func draw(at seconds: Double) async throws -> CGImage
    func close()
}
// On StonePictures, beside openLight(_:):
func openBirth(_ job: StoneJob) async -> (any StoneBirthSession)?
func prepareBirth(like inputs: StoneInputs) async
```

**Produces, Android:** the same shapes in Kotlin (`StoneBirthFilm`, `StoneBirthClock`, `interface BirthSession { val film; suspend fun draw(seconds: Float): ImageBitmap; fun close() }`), opened by the queue beside its light session.

- [x] **Step 1: Tests, both phones.** `birthMatchesGolden`: id and clock for the 23 golden births. `endsOnThePicture`: at `ends`, within the limits the golden stones already use. `closedMidBirth`: `draw` throws, nothing is left allocated. `oneAtATime`: opening a birth closes the light, and the reverse.
- [x] **Step 2:** Implement on the model of `keepBaked` and `relight`: two bakes (the stone, and the stone before the tool), then one light pass per image, written straight to a shared texture. Quartz growing draws two layers from progress 0.9 and adds their shares.
- [x] **Step 3: Measure on the iPhone 15 and the Pixel 8**, in the bench app and the Stone Lab, at hero size: time to the first image (cold, then warm), images per second, memory above the start, for the 23 pairs. **The bar: 30 images a second, first image within 1.5 s when the material was prepared.**
- [x] **Step 4:** For a pair under the bar, in this order: two thirds of the side, as the light does; ask Android to hold the clock (`PerformanceHintManager`, as the light does); a lighter shader, looked at by the maintainer. If one still misses it, say so and stop.
- [x] **Step 5:** Write the figures here. Commit per phone: `feat(ios): draw the birth of a stone`, `feat(android): draw the birth of a stone`.

**Measured on 2026-12-29 and 30**, the 23 pairs at 168 points, the film played twice as fast, an image a frame of a 60 Hz screen at most, drawn at two thirds of the side until the last:

| | iPhone 15 | Pixel 8 |
|---|---|---|
| Images a second | 49 (night opal) to 58 | 58 to 59 |
| Until the first image, prepared | 0.24 to 0.73 s | 0.41 to 1.17 s |
| Last image, whole | 15 to 81 ms | 9 to 63 ms |
| Memory above the start | 49 to 60 MB, quartz growing 92 | 7 to 220 MB of graphics, read in large steps |
| Building the shaders, once per install | 0.1 to 0.5 s on the bench, some of it possibly kept by the system | 2 to 22 s, phone locked (see below) |

- Every pair is over the bar. The bench runs alone: the ceremony's screen adds its own work, so Tasks 6 and Android's own measure again.
- **The first birth of a matter on a Pixel must be prepared well ahead.** The phone was locked, which keeps an app on its four small cores: stones at rest took 5 to 16 s there, against 1 to 4 s measured before with the screen lit. So 2 to 22 s should be about 1 to 6 s on a lit phone; that is an estimate, still to measure. It happens once, then the programs are kept (under 55 ms).
- A birth called the whole light up to four times, and the Pixel's compiler copied it out each time: the night opal took 64 s. `lights` in `reveals/common.ts` calls it once, in a loop of two; the web's 115 images are the same before and after. The loop costs the drawing a little: at the full side the night opal fell from 42 images a second to 29, hence the two thirds on Android too.
- Pictures against the web's, 23 pairs at five moments: the iPhone's all pass. The Pixel's pass but the onyx's ten, just over the limit (colour mean 0.30 to 0.41 for 0.3, p99 4 to 6 for 3), at every moment alike, the stone at rest included: a few glints in the opal seam and the edge of the shadow. It cannot be seen; why this onyx and not the golden ones was not looked for.
- Not measured: the iPhone XR (its signing profile does not list it).

**What differs from the tasks above:** `layout.js` hands iOS the film already sampled, so the plan has no `course` nor `timeOffset`; a light asked for during a birth is refused rather than ending it, since a light tries again every 5 s; the other stones wait while a birth plays; Android's seconds are `Double`; the quartz dissolves into the resting stone from 0.96.

---

## Part 2 · iOS

### Task 5: The timeline holds a birth

**Files:** Modify `Features/Complete/Ceremony/StoneCeremonyTimeline.swift`, `StoneCeremonyFrame.swift`, `StoneCeremony.swift`. Tests: their three test files.

**Produces:** `StoneCeremonyTimeline(size:polarity:quiet:mode:birth: Double?)`, where `birth` is the clock's `ends` and nil plays today's act. `StoneCeremonyFrame.birth: Double?` (seconds since contact, nil when the picture shows).

| Beat | With a birth |
|---|---|
| `contact` | unchanged |
| birth | seconds `t − contact`; 0 before contact, `birth` after its end |
| `rested` | `contact + birth` |
| `nameIn`, `karmaIn`, `continueIn`, `pause` | the same distances from `rested` as today |

- [x] **Step 1: Tests.** `birthRunsFromContact`: at `contact + 1`, 1 s. `nothingBeforeTheEnd`: name, karma and button at 0 until `rested`. `theSignSetsTheLength`: medium highlight, long dawn, twenty-two strokes: `birth` 8.2, `pause` = 0.28 + 8.2 + 0.56 = 9.04. `quietKeepsThePace`: quiet: contact 0.525, the strokes as long as elsewhere. `withoutABirth`: every beat equal to today's. `continueOnlyAfterTheBirth`: a tap anywhere during the birth changes nothing and returns false (D3).
- [x] **Step 2:** Run the three suites. Expected: FAIL. **Step 3:** Implement. **Step 4:** PASS.
- [x] **Step 5:** Commit: `feat(ios): make room for a birth in the ceremony`.

### Task 6: The stage plays it

**Files:** Create `Ceremony/StoneBirthPlayer.swift`. Modify `StoneCeremonyGate.swift`, `StoneCeremonyStage.swift`, `StoneCeremonyColumn.swift`, `CompleteRicherStep.swift`, `CompleteFlowView.swift`, `SuccessStone.swift`. Tests: `StoneBirthPlayerTests.swift`, `StoneCeremonyGateTests.swift`.

**Produces:**

```swift
@Observable @MainActor final class StoneBirthPlayer {
    private(set) var image: CGImage?
    private(set) var film: StoneBirthFilm?
    /// True when the first image is there. False after `StoneCeremonyGate.limit` (3 s with a birth), or when no birth can be drawn.
    func ready(_ job: StoneJob, from pictures: StonePictures) async -> Bool
    /// Asks for the image nearest to `seconds`; skips those the phone has no time for.
    func show(_ seconds: Double)
    func close()
}
```

- [x] **Step 1: Tests**, with a fake session. `gateWaitsForTheBirth`; `tooLate`: past 3 s, the ceremony starts with the finished stone and no birth joins later; `drawsOneAtATime`: three asks during one drawing give one more drawing, the last; `leftMidBirth`: inactive during the birth, then the pause with the kept picture; `failsMidBirth`: the same; `doubleTap`; `themeMidBirth`.
- [x] **Step 2:** `CompleteFlowView` calls `prepareBirth` where it readies the material today (`SuccessStone.material`), once the valence and the emotion are chosen.
- [x] **Step 3:** The stage draws `player.image` over the hero's slot at 1.9 times its side, and the kept picture underneath from progress 1. At the end the picture is shown first, then the birth's image removed in the next frame.
- [x] **Step 4:** The background is the step's own and stays so: no colour of the birth is painted behind the stone (D4). The ripples stay. Check that the birth's image has no visible edge on either theme, the long dawn's shadow above all.
- [x] **Step 5:** A tap during the birth does nothing (test `aTapDoesNotSpoilIt`). Leaving the app and coming back fades the birth to the picture in 0.15 s.
- [x] **Step 6:** At the pause: close the birth, then let `StoneLightView` lead the hero (D7). On Continue the light goes back to the kept picture before the first frame of the flight.
- [x] **Step 7:** Film the 23 births on the simulator, both themes, and look at each. Suites pass. Commit: `feat(ios): play the birth of a stone`.

### Task 7: Haptics, then the phone

**Files:** Modify `StoneCeremonyScore.swift`, `StoneCeremonyDriver.swift`. Test: `StoneCeremonyScoreTests.swift`.

**Produces:** `StoneCeremonyScore.act1(_:clock: StoneBirthClock?, hapticsOn: Bool)`.

| Event | When | Intensity / sharpness |
|---|---|---|
| Thud, echo | contact, +70 ms | unchanged |
| The tool | from `begins` to `closes`: one continuous grain, its strength following `pressure`; a light touch as each stroke starts | 0.22 × pressure², touch 0.12 / 0.85 |
| Last tap | `closes` + 0.12 s | 0.45 / 0.60 |
| Shocks | the break | 0.60 / 0.70 at the crack, then 0.20 / 0.40 per shard |

- [x] **Step 1: Tests.** `oneGrainForTheSign`: whatever the strokes, one grain, as long as the cut, never silent before its end. `floor`: no two events within 25 ms for the ten births. `noSignNoTicks`; `quietIsSilent`; `goldMendingHasTwoShocks`.
- [x] **Step 2:** Implement; suites pass. Commit: `feat(ios): feel the stone being cut`.
- [ ] **Step 3: On the iPhone 15**, installed for the maintainer: at least one highlight, one neutral, one lowlight and one quiet pebble, small and large, dark and light; the app left in the middle; low power; Reduce Motion; the light at the pause. The values above are tuned there. **Their approval is what Android and the web copy.**
- [x] **Step 4:** `apps/ios/CLAUDE.md`; decision log: "The birth takes the carving's place" with D1 to D3, amending 2026-11-26 (#1691). Tick #1700's lines that no longer hold.

**As built on iOS (2026-12-30), for Android and the web to copy:**

- The kept picture lies under the birth at 1 % from the first frame. At the end both change place at once, so nothing is drawn twice and no frame is empty.
- A birth is lost in the background, not when the app is only inactive: a notification banner does not end it. A theme that changes ends it too.
- A birth lost on the way brings the words in from that instant, never all at once. Its haptics stop.
- A stone whose picture cannot be drawn is not born: there would be nothing to end on.
- What the birth needs is made ready twice: when the feeling is chosen, and again as the pebble is saved, since the engine may have rested in between.
- The grain of the tool has its own haptic pattern. In one pattern with the taps, its curve would weaken them.
- None of #1700's lines was about the ceremony: nothing to tick there.

**Measured on the iPhone 15 (2026-12-30)**, the real success step in Release, in an app of its own, all 23 births:

- 55 to 60 images a second; the opal of a hard night, 45. No image lasted more than 38 ms, and no birth was lost.
- The screen itself kept its 60 frames a second, through the birth and the flight to the week: one late frame in all.
- The first image comes 0.3 to 1.3 s after the step opens, right after a fresh install included. With nothing made ready at all, 2.8 s: close to the 3 s limit, so the preparation matters.
- 49 to 98 MB for the whole app, and the phone never warmed up.

**The maintainer's first trial (2026-12-30), and what replaced Task 7's score.** Verdicts: out of step by the end; far too shy for a ceremony; a long stroke soft where a stone is being cut; short marks not dry enough; nothing for the breath, the veins; and no silence for the hard moments. The rule since: **what is seen is felt, as matter would do it.**

- The score comes from the package: `feelOf` (`src/reveal-feel.ts`), taps and hums in seconds from contact, for every surface. Android ports it with its tests; the web reads it as it is. Tasks 9 and 13 take it instead of Task 7's score.
- The tool: a blow as each stroke enters, a strong grain that bites as it runs, a dry blow alone for a mark as short as an eye, a last blow when the sign is whole.
- The stone's own events are in `src/reveals/felt.ts`, at the progress their shader shows them: the crack that runs, the stone that gives way, its shards, the vein that opens and fills, the chips that drop, the embers that tick, the breath.
- Images and score agree within 7 ms on the 30 golden births. The lateness was the phone's: a cold haptic engine takes 70 to 130 ms and the score waited for it. It now keeps its time, and allows 30 ms for an image to be drawn and shown.
- Second trial, 2026-12-30: "vraiment vraiment bien". Only the breath was too low and heavy: it is now high and light (`BREATH`: edge 0.05 to 0.9, force 0.55 to 0.35).
- The light at the end was rushed: 0.6 to 0.85 s, there and back. It now takes about 2 s and leans further (0.88 for 0.65). The six plain cuts only; the embers, the vein and the break end without it, as before.
- The light answers the phone much sooner (`StoneLean`): seven tenths of the way at 8.5 degrees, where it took 17.5. It has no end to hit, and past 16 degrees the rest follows, so that turning back shows at once. The opened pebble has the same. **Android keeps the old numbers in `StoneTilt.kt` until the maintainer approves these; Task 11 then copies them.**
- **Two taps on the stone finish it at once** (amends D3): a 0.15 s fade to the kept picture, one blow, then the words and Continue in about half a second. One tap still does nothing. VoiceOver has it as a button, "Skip the ceremony". Android and the web do the same.
- The accelerometer does not see the haptics, even at full force: only a hand can judge them.

---

## Part 3 · Android

Transcribed from `apps/ios/Pebbles/Features/Complete/Ceremony/`, in a new `features/path/complete/ceremony/`. The same names in Kotlin, the same numbers, the same tests.

### Task 8: The machine

**Files:** Create `StoneCeremonyTimeline.kt`, `StoneCeremony.kt`, `StoneCeremonyFrame.kt`, `StoneCeremonyLayout.kt`, and a JVM test for each.

- [x] Port the four files and every one of their iOS tests, with the same expected values. Time in seconds from `withFrameNanos`, as the month intro does. Reuse the waves, dip and glint of `StoneMotion.kt`.
- [x] Modes: `lowPower` from `PowerManager.isPowerSaveMode`, `reducedMotion` from an animator scale of 0. Low power wins.
- [x] Commit: `feat(android): the clock of the stone ceremony`.

### Task 9: The haptics

**Files:** Create `StoneCeremonyScore.kt`, `StoneCeremonyVibrator.kt`. Modify `IntroVibrator.kt` only to share what both need. Tests: `StoneCeremonyScoreTest.kt`, `StoneCeremonyVibratorTest.kt`.

- [x] The score is Task 7's, same tests. Three ways to play it, best first: a composition (`PRIMITIVE_THUD`, a train of `PRIMITIVE_LOW_TICK` as long as the cut, scaled by the pressure, `PRIMITIVE_CLICK`), a waveform, `performHapticFeedback(CONFIRM)` at contact only. The phone's touch feedback setting and Pebbles' own switch are obeyed.
- [x] The success haptic leaves `CompleteFlowModel`: a completed pebble plays nothing by itself, the ceremony does. `CaptureFlowModel` keeps its own, and a failure keeps its warning. Test both.
- [x] Commit: `feat(android): the haptics of the stone ceremony`.

### Task 10: The step

**Files:** Create `StoneCeremonyStage.kt`, `StoneBirthPlayer.kt`, `StoneCeremonyColumn.kt`. Modify `RecordRicherStep.kt` (its `StoneBlock` of 240 dp goes), `RicherWeekRow.kt` (the day shows its stone, not a dot), `CompleteFlowScreen.kt`. Tests: Robolectric, one per case.

- [x] The gate and the player are Task 6's, same tests, `leftMidBirth` through the lifecycle, `themeMidBirth` through a recreated activity: the ceremony comes back settled, not replayed.
- [x] `CompleteFlowScreen` prepares the birth where it warms the picture, but as soon as the valence and emotion are known. The hero is 122 / 158 / 168 dp wide, the landing 24 / 28 / 34 dp.
- [x] The step comes in by a cross-fade. The background and the system bars never change (D4).
- [x] TalkBack: the stage says nothing; the name takes the focus at the pause. The back gesture closes at any time, as the close button does.
- [x] Done still opens "Sa carte": its place after the richer rows does not change.
- [x] `./gradlew ktlintCheck lint testDebugUnitTest assembleDebug bundleRelease`, all green. Commit: `feat(android): the stone ceremony`.

**As built.** iOS as merged wins over this text. The touch is the package's `feelOf`, played as one waveform of changing strength: Android plays one vibration at a time, so taps and hums are mixed. The ready-made blows are in the debug « Cérémonies » app only, to be compared by hand. Two taps on the stone finish the birth.

### Task 11: On the Pixel 8

- [ ] Task 7's list, on a release build. Beside the iPhone: the same pebble, the same birth.
- [ ] `apps/android/CLAUDE.md`: the row "Sa carte follows the Complete flow's success step, not a stone ceremony" goes. Decision log: one line. Close #1692 on merge.

---

## Part 4 · Web

### Task 12: The machine and the week row

**Files:** Create `apps/web/lib/record/ceremony/{timeline,ceremony,frame,layout}.ts` with tests, `apps/web/components/record/complete/WeekRow.tsx`.

- [ ] Port the machine with iOS's tests and values. `lowPower` does not exist on the web: two modes.
- [ ] `WeekRow({ date, stone, opacities })`: seven days from the reader's first day of the week, as the Path's weeks count them, the pebble's day holding the landing stone. Class names static; day names from `next-intl`'s formatter.
- [ ] Commit: `feat(web): the clock and the week of the stone ceremony`.

### Task 13: The birth in a worker

**Files:** Create `apps/web/lib/stones/birth/{birth-studio.ts,birth.worker.ts,birth-player.ts,birth-player.test.ts}`, on the model of `lib/stones/light/`.

**Produces:** `openBirthStudio(job: PictureJob): Promise<BirthStudio | null>` with `{ film, draw(seconds): Promise<ImageBitmap>, close() }`; `null` where workers have no WebGL: the finished stone is shown, never a birth on the page itself.

- [ ] Tests with a fake studio: `tooLate`, `drawsOneAtATime`, `leftMidBirth` (the tab is hidden), `doubleTap`, `notReloaded` (`successStone().reloaded` false: no birth).
- [ ] The sentence opens the studio once its emotion is chosen and the page has rested 0.2 s, and the success step takes it over. A changed answer that changes the material or the birth closes it and opens another. Leaving the flow closes it.
- [ ] Commit: `feat(web): draw the birth of a stone away from the page`.

### Task 14: The step

**Files:** Create `components/record/complete/StoneCeremony.tsx`. Modify `CompleteSuccessStep.tsx`, `SentenceFlow.tsx`, `lib/i18n/messages/{en,fr}.json` (Continue; insert as text). Tests: `lib/record/sentence-render.test.ts`, `ceremony-render.test.ts`.

- [ ] One `requestAnimationFrame` clock writes the frame to refs, not to state; it stops at the pause and at the end. The flight moves by `transform`, between the hero's box and the day's, measured at Continue.
- [ ] The heading takes the focus at the pause. Enter and Space do nothing during the birth; Escape does what the close button does.
- [ ] The rows and Done are `inert` until they are in. Held while the collection saves, as today.
- [ ] Reduced motion: the finished stone, then the cross-fade. Without a worker: the acts without the birth.
- [ ] Lint, tests, production build. Then with the service worker on: Chrome on the Pixel 8, Safari on the iPhone 15 and the Mac, Firefox. The first image within 3 s, or the finished stone.
- [ ] Commit: `feat(web): the stone ceremony`. Close #1693 on merge.

---

## Checks that close the stack

- [ ] The same three pebbles made on the three surfaces: the same birth, the same stone.
- [ ] On each surface: a tap during the birth, close in the middle, signs of 3 and 22 strokes, a very long sign, leave and come back, no sign, two emotions, quiet, reduced motion, dark and light.
- [ ] Ten pebbles in a row on each phone: memory back to where it was, no heating reported.
- [ ] Arkaik: the richer step's view (`V-record-success`) and its acceptances to `development` when each surface starts. No new view.
- [ ] Decision log, the parent plan's Stack 5 line, lessons learned here.

## Around it

- The new creation flows (#1914 for iOS, #1915 for Android) hand over to the ceremony and do not change it. Whichever lands second keeps two things: the birth is prepared once the emotions are known, and the step receives the saved pebble.
- Not in this stack: the sounds themselves (D9b), a way to play a birth again from the opened pebble, the month wrap.
