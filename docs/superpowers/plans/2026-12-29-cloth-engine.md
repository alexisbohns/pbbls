# The cloth engine (part 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** One package draws the raked sand, the cotton with its thread and names, the tongue and the patch, and the iPhone draws them from it within the limits of the spec. No user sees anything yet.

**Architecture:** `@pbbls/cloth` holds the layouts (TypeScript) and the shaders (GLSL). Its generator writes the iPhone's copy: Metal shaders and one script run in JavaScriptCore, as `@pbbls/stones` does. A small Swift engine draws off the main thread, a store keeps the pictures, and a page of the developer lab measures them.

**Tech Stack:** TypeScript, WebGL2, esbuild-wasm, Vitest, Metal, JavaScriptCore, Core Text, SwiftUI iOS 17, Swift Testing.

**Spec:** `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`, sections C1, C2, C5, C6 (its drawing), C7 (its sizes) and the appendix. Approved drawing code, inputs and pictures: `docs/superpowers/specs/assets/2026-12-29-cloth/`, called `assets/` below.

## The stack

| Part | Tasks | Branch | PR title |
|---|---|---|---|
| 1a | 1–5 | `feat/1934-cloth-engine` | `feat(core): one engine for sand, cloth and thread` |
| 1b | 6–8 | `feat/1934-cloth-engine-ios` | `feat(ios): draw cloth with metal` |
| 1c | 9–11 | `feat/1934-cloth-pictures-ios` | `feat(ios): keep the pictures of the cloth` |

Issue: #1934. Approved by the maintainer on 2026-12-29, one agent per task. Branch from an up-to-date `main`. Parts 1b and 1c touch `apps/ios/`, so each merge ships a TestFlight build in which nothing changes. Each merge needs the maintainer's own yes.

## What is already known

- **Placing the ring costs more than expected.** In JavaScriptCore without its compiler, on the Mac: 141 ms for the full month (62 pebbles), 26 ms for the typical one. Skipping the pairs that provably cannot touch gives the very same positions in 52 ms and 13 ms; the most crowded months take up to about 120 ms (Task 3). Since part 1b the ring takes about 28–33 ms for the full month and 8–10 ms for the typical one, and the most crowded golden month about 34.
- **A long band does not fit in memory in one piece.** Twelve people make about 1,130 points: at six pixels a point, the working textures alone pass 80 MB. Hence D3.
- **The phone's first reading** is under Task 8. A quick second launch is far cheaper than the first after an install, when iOS compiles the shaders.

## Decisions this plan takes

- **D1. The phone runs the package's script**, as for the stones. Swift holds no colour, size or rule of the cloth.
- **D2. `Sign` gains one field, `drawn`**: the drawing's longest side before it was brought to 160. Without it a tiny drawing cannot stay tiny (C5). No stone changes, but the stones' engine version does: kept stones are drawn again once, identical, on every surface.
- **D3. Cloth is drawn in columns** of at most 500,000 pixels (about 8 MB of working textures), which reuse the same working textures. The picture has one copy, which the GPU draws in and the image reads. Each column overlaps its neighbours by 4 points, the reach of the shadows, so no seam shows.
- **D4. No distance texture for thread.** The weave pass reads the drawing's segments itself. One texture less, and no half-float rounding in the twist of the thread.
- **D5. The sand is a transparent layer**, since an opaque square would show its edge as soon as the picture is compressed. The layer is worked out for one paper, `CLOTH.paper`, the approved board's. The month card's paper (`stock`: white by day, 27 27 30 at night) is not that one, so a cream card or a sand made for white is an open question to settle before the cover is built.
- **D6. The app writes the names**, since only it has the font: it hands the engine a mask of the letters, one slice a column (`Column.letters`), so that no texture is wider than 4096 pixels however long the band. The rules of the letters (`src/lettering.ts`) and everything after the mask are the engine's.
- **D7. A patch is its own picture**, laid over the band by the app. One kept picture serves the band, the profile and the editor.
- **D8. The stones' Metal translator and byte packer become functions of a table**, so cloth uses them too. The files they write for the stones stay identical to the byte.
- **D9. The store's size limit is 40 MB**, least recently used first. Order comes from a counter in an index file: file dates would have to be declared to Apple.
- **D10. An emoji in a name is left out of the cloth**, since it cannot be sewn in one thread. A name made only of emoji gives no letters. VoiceOver reads the name in full.

## Global Constraints

- Limits on the iPhone 15: one band, one patch or one sand **100 ms** the first time and **10 ms** from the cache; **40 MB** above rest while drawing; **1 MB** added to the download. If one is missed, stop and show the maintainer the figures.
- Cotton and patches are drawn at twice the screen's density, then reduced by one bilinear tap. The sand is drawn at the density itself, its slopes taken over a third of a point, as on the board. Density is the screen's scale, at most 3.
- Lengths in the package are points, never pixels: the boards' pixel offsets are divided by 6.
- Full 32-bit floats in shaders, never `half`. Drawings hold at most 700 segments (`MAX_SEGMENTS`).
- iOS 17 APIs only, no `if #available`. `@Observable`, Swift Testing, `os.Logger`, never `print`. No colour literal in Swift.
- Nothing runs at rest: no timer, no display link, no graphics memory held after 20 s.
- Nothing of the cloth is reachable outside the developer lab (`#if DEBUG`).
- Generated files are never edited by hand. `packages/stones/golden/` never changes.
- No user-facing string, no permission, no file dates. PR bodies say `Data safety: no change`.
- Tests run on a simulator and a `-derivedDataPath` private to the worktree. After `xcodegen generate`, delete that build folder before trusting a build.

## Review Focus

1. **A name that is not plain Latin** (Arabic, Vietnamese accents, an emoji, forty letters): readable, whole, never cut at the edge of its strip. Task 7, `writesDifficultNames`.
2. **A drawing that is empty or broken**: bare cloth, no error. Task 2, `leaves an empty or broken drawing out`, and Task 7, `drawsBareCloth`.
3. **The app goes to the background while cloth is drawn**: drawn again on return, never marked as failed. Task 9, `backgroundIsNotAFailure`.
4. **Sign-out while a band is being drawn**: it holds people's names, so nothing of it is kept for the next account. Task 9, `signOutDropsWhatIsUnderWay`.
5. **A long band**: no visible line where two columns meet. Task 5 and Task 7, `columnsAgree`.

---

## Part 1a · The package

### Task 1: Share what the stones already have

**Files:**
- Modify: `packages/stones/src/sign.ts`, `packages/stones/scripts/ios/{metal,metal-runtime,pack}.ts`, `packages/stones/package.json`
- Create: `packages/stones/scripts/ios/translate.ts`
- Test: `packages/stones/src/sign.test.ts`, `packages/stones/scripts/ios/pack.test.ts`

**Produces:**
- `Sign.drawn: number`
- `translator(kit: { uniforms: readonly Uniform[]; textures: readonly string[]; prefix: string }): (source: string, id: string, pass: { targets: 1 | 2; topDown: boolean }) => string`, where `prefix` `"Stone"` gives `StoneUniforms`, `StoneVertex`, `StoneTwo`, `stoneLinear`
- `header(kit, written: string): string`
- `packer(uniforms: readonly Uniform[]): { bytes: number; offsetOf(name): number; pack(values): ArrayBuffer }`
- Package exports `./sign`, `./tools/translate`, `./tools/pack`, `./tools/uniform-table`

- [ ] **Step 1:** Write the failing tests:

```ts
it("says how large a drawing was", () => {
  expect(signFrom([{ d: "M60 60L100 90", width: 6 }])?.drawn).toBeCloseTo(40, 6)
  expect(signFrom([{ d: "M0 0L200 0", width: 6 }])?.drawn).toBeCloseTo(200, 6)
})
it("packs any table by Metal's rules", () => {
  const { bytes, offsetOf } = packer([{ name: "uA", type: "float", count: 1 }, { name: "uB", type: "float3", count: 2 }])
  expect([offsetOf("uB"), bytes]).toEqual([16, 48])
})
```

- [ ] **Step 2:** Run `npm run test --workspace=@pbbls/stones`. Expected: FAIL on both.
- [ ] **Step 3:** Fill `drawn` in `read` (the variable `side`) and in `namedSign` (its box's longest side). Move the translation and packing code behind the two functions; `metal.ts` and `pack.ts` keep their exports, built from the stones' table.
- [ ] **Step 4:** Run `npm run generate --workspace=@pbbls/stones`, then `git diff --stat`. Expected: under the apps, only version strings, `layout.js` and Android's numbers file changed; no `.metal` or `.h` file. If a shader changed, the move is wrong.
- [ ] **Step 5:** Run `test`, `check` and `golden:jsc` in `@pbbls/stones`. Expected: green, `golden/` untouched.
- [ ] **Step 6:** Commit `quality(core): let another engine use the stones' tools`.

### Task 2: The package, its data and a drawing as thread

**Files:**
- Create: `packages/cloth/{package.json,tsconfig.json,vitest.config.ts}` (after the stones' own), `src/{types,colours,noise,thread}.ts`, `golden/inputs.json` (a copy of `assets/inputs.json`), `.github/workflows/cloth.yml` (after `stones.yml`)
- Test: `src/{thread,colours}.test.ts`

**Interfaces:**
- Consumes: `signFrom`, `Sign.drawn`, `MAX_SEGMENTS`
- Produces, in `types.ts`:

```ts
export type RGB = readonly [number, number, number] // 0..255
export type Drawing = readonly GlyphStroke[] | null
export type Shape = "round" | "pebble" | "pentagon" | "hexagon" | "shield"
export type Ground = "rays" | "plain" | "chevrons" | "waves"
export type ThreadSet = "garance" | "sapin" | "nuit" | "ocre" | "prune" | "ecru" | "ciel" | "rose" | "encre"
export interface Mark { x: number; side: number; strokes: Drawing } // null: bare cloth, a patch goes there
export interface Band {
  kind: "band"; width: number; height: number; centre: number
  /** The cloth folds out of sight at both ends (the cover); otherwise it runs past the picture. */
  ends: boolean
  marks: readonly Mark[]
  /** The strip the names are written in, from the band's top: nothing of them shows outside it. Null without names. */
  names: { top: number; height: number } | null
}
export interface Tongue { kind: "tongue"; end: "round" | "split" }
export interface Patch {
  kind: "patch"; radius: number; shape: Shape; threads: ThreadSet; ground: Ground
  stitching: 1 | 2 | 3 | 4; scallop: readonly RGB[] | null; strokes: Drawing
}
export interface Sand { kind: "sand"; side: number; pebbles: readonly RingPebble[] }
export interface RingPebble { day: number; intensity: 1 | 2 | 3 }
export type Piece = Band | Tongue | Patch | Sand
```

- `threadOf(strokes: Drawing, room: number): { ends: Float32Array; along: Float32Array; count: number } | null`: four floats a segment for each array, in points around the mark's centre, y down. `ends` is from, to; `along` is distance from the stroke's start, the stroke's length, 0, 0
- `threadRadius(side: number): number`, half the thread's width: a flat stroke is twice as wide
- `CLOTH: { day; night }`, `THREAD_SETS: Record<ThreadSet, { cloth; border; drawing }>`

- [ ] **Step 1:** Write the failing tests:

```ts
it("fits a drawing in its room and keeps a tiny one small", () => {
  expect(widest(threadOf(line(200), 54))).toBeCloseTo(54, 2)
  expect(widest(threadOf(line(45), 54))).toBeCloseTo(27, 2) // 45 / 90 of the room
})
it("leaves an empty or broken drawing out", () => {
  for (const strokes of [null, [], [{ d: "" }], [{ d: "M nonsense" }]]) expect(threadOf(strokes, 54)).toBeNull()
})
it("keeps a dot as one knot", () => expect(threadOf(inputs.hard.point, 54)).not.toBeNull())
it("starts each stroke again at zero", () => expect(startsOf(threadOf(inputs.people.mara, 54))).toHaveLength(strokesOf(inputs.people.mara)))
it("stays within the shader's limit", () => {
  for (const strokes of Object.values(inputs.hard)) expect(threadOf(strokes, 54)!.count).toBeLessThanOrEqual(700)
})
it("sets the thread's radius by the size", () => {
  expect([threadRadius(30), threadRadius(54), threadRadius(150)]).toEqual([1.05, 1.35, 2.5])
})
```

`line(n)` is one horizontal stroke `n` units long; the other helpers live in the test file. Also hold `CLOTH` and `THREAD_SETS` to the spec's appendix, value by value.

- [ ] **Step 2:** Run `npm install` then `npm run test --workspace=@pbbls/cloth`. Expected: FAIL, modules missing.
- [ ] **Step 3:** Implement. Scale is `room · min(1, drawn / 90) / 160`. `threadRadius` is `clamp(0.025 · side, 1.05, 2.5)`. `noise.ts` holds the GLSL of `hash`, `vn` and `fb` from `cloth.ts`, with `uint` arithmetic.
- [ ] **Step 4:** Run the tests and `npm run build --workspace=@pbbls/cloth`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(core): start the cloth engine`.

### Task 3: Where things go

**Files:** Create `packages/cloth/src/{ring,row,tongue,outline}.ts`, `golden/ring.json`, and a test beside each.

**Produces:**
- `ringOf(pebbles: readonly RingPebble[]): { x: number; y: number; width: number }[]`, points in a 361 square, in the order given
- `rowOf(row: { widths: readonly number[]; side: number; gap: number; end: number; viewport: number }): { width: number; centres: number[]; scrolls: boolean }`; `widths` are the names'
- `TONGUES: Record<"round" | "split", { width; height; cut; patchRadius; patchCentre; nameTop }>`, the table of C7
- `outlineTable(shape: Shape, radius: number, scallop: boolean): Float32Array`: 1441 × 4 floats (radius, slope, arc, core), as `rad`, `slope`, `arc`, `core` in `patch`

- [ ] **Step 1:** Write `golden/ring.json` with the untouched `ring(m, 131, 90, 168, 1.35, 0.87)` of `assets/sand.ts` for the three months of `inputs.json` and for months of 0, 1, 40 and 60 pebbles, half of them bunched six a day. Rounded to 1/100.
- [ ] **Step 2:** Write the failing tests:

```ts
it.each(golden)("places $name as the approved picture does", ({ pebbles, places }) => {
  ringOf(pebbles).forEach((at, i) => { expect(at.x).toBeCloseTo(places[i].x, 1); expect(at.y).toBeCloseTo(places[i].y, 1) })
})
it("centres a row that fits", () => {
  expect(rowOf({ widths: [40, 40], side: 54, gap: 26, end: 26, viewport: 393 })).toEqual({ width: 393, centres: [149.5, 243.5], scrolls: false })
})
it("cuts someone when the row goes past the screen", () => {
  const { centres, scrolls } = rowOf({ widths: Array(6).fill(40), side: 54, gap: 26, end: 26, viewport: 393 })
  expect(scrolls).toBe(true)
  expect(centres.some((x) => x - 34 < 393 - 8 && x + 34 > 393 + 8)).toBe(true)
})
it("closes the patch's edge on itself", () => {
  for (const shape of SHAPES) expect(first(outlineTable(shape, 60, false))).toBeCloseTo(last(outlineTable(shape, 60, false)), 4)
})
```

- [ ] **Step 3:** Run the tests. Expected: FAIL.
- [ ] **Step 4:** Implement. In `ringOf`, give exactly the positions of comparing every pair on every turn: a pair may be skipped only while it provably cannot touch (listed as farther than its need plus 32 points; listed again as soon as a stone has moved 16, halfway through a turn too). In `rowOf`, a person takes `max(name, side + 14)`. When the row is wider than the viewport and nobody is cut by at least 8 points, widen every gap one point at a time, up to 24.
- [ ] **Step 5:** Run the tests. Expected: PASS. Commit `feat(core): place the ring, the row and the patch's edge`.

### Task 4: The shaders

**Files:** Create `packages/cloth/src/glsl/{cotton,patch,sand,light,programs}.ts`, `src/plan.ts`, `scripts/ios/uniform-table.ts`; tests `src/plan.test.ts`, `src/glsl/programs.test.ts`.

**Produces:**
- `planOf(piece: Piece, look: { density: number; night: boolean }): Plan`

```ts
export interface Plan {
  /** Drawn first into two targets, then lit. The sand has the one pass, `sand`, and no columns to share. */
  material: "cotton" | "patch" | "sand"
  /** The picture, in pixels, and the empty room around the cloth in points: 12, 10 for a patch, 0 for the sand. */
  width: number; height: number; pad: number
  /** Side by side, in the picture's pixels. `drawn` is with the 4 points it shares, at twice the density (the sand: at the density). */
  /** `letters` is the slice of the names the column reads, in the pixels of `drawn`; null without names. */
  columns: readonly {
    x: number; width: number
    drawn: { x: number; width: number; height: number }
    letters: { x: number; y: number; width: number; height: number } | null
  }[]
  uniforms: readonly Uniforms[] // one a column
  thread: { width: number; height: number; floats: Float32Array } | null // rgba32f: two rows a mark, ends then along
  outline: Float32Array | null
}
```

- Textures `tThread`, `tOutline`, `tNames`, `tRelief`, `tDye`. Programs `cotton_weave`, `patch_weave` (two targets: `rg32f` height and distance inside; `rgba8` colour, its alpha 1 where thread stands up), `cotton_light`, `patch_light`, `cloth_sand`
- `COLUMN_PIXELS = 500_000`, `REACH = 4`

- [ ] **Step 1:** Write the failing tests: a band 393 × 146 at density 3 makes a picture of 1251 × 510; its columns join without a gap or an overlap and each `drawn` is within `COLUMN_PIXELS`; a band of twelve people and one 40 points high also pass; every mark whose cloth touches a column is in that column's uniforms, at most 8; a sand of side 300 has the uniforms of side 361 at a smaller scale; every uniform a shader declares is in the table.
- [ ] **Step 2:** Run them. Expected: FAIL.
- [ ] **Step 3:** Port the drawing code:
  - `cotton`: `draw` with kind `"coton"`, its hem, `tongue` and `ends`, then the names. Skip a mark's segments when the pixel is more than 7 points outside its room. The letters' depth is searched within 1 point in the mask.
  - `patch`: `patch` without level 5 and `"or"`, and without the shapes and grounds `types.ts` does not name. `rays` is `"soleil"`, sixteen rays. `scallop` is the `trims` path.
  - `sand`: the branch `"seul"` and `relief`, in one pass that computes its height three times.
  - `light`: the last loop of `draw` and of `patch`. A sample outside the cloth is found by the same function as inside, never by clamping.
  - The sand's output, premultiplied, on the paper `CLOTH.paper` (day 254 249 239, night 19 19 21):

```glsl
// `lit` is the colour wanted on `paper`; the least alpha that can give it.
vec3 up = (lit - paper) / (1. - paper), down = (paper - lit) / paper;
float a = clamp(max(max(max(up.x, up.y), up.z), max(max(down.x, down.y), down.z)), 0., 1.);
o0 = vec4(clamp(lit - paper * (1. - a), 0., a), a);
```

- [ ] **Step 4:** Run the tests. Expected: PASS. Commit `feat(core): the cloth's shaders`.

### Task 5: Draw it, and compare with the approved pictures

**Files:** Create `packages/cloth/src/{renderer,index,version}.ts`, `scripts/{outputs,render-pictures,pictures-page}.ts`, `CLAUDE.md`; test `scripts/outputs.test.ts`.

**Produces:**
- `ClothRenderer.create(): ClothRenderer | null`, `draw(canvas, piece, look, names?: (context: CanvasRenderingContext2D) => void): void`, `dispose()`; `names` writes the letters in points from the band's corner and is called once a column; `null` when WebGL2 or `EXT_color_buffer_float` is missing
- `CLOTH_VERSION`, a digest of `src/` (tests, `index` and itself apart) and of the stones' `sign.ts`
- Commands `generate`, `check`, `pictures -- <folder>`

- [ ] **Step 1:** Write the renderer and the page, on the model of `render-golden.ts`. The page loads the app's `Ysabeau.ttf` for the names (600, 16 points, spacing −0.15, plus a 0.35 stroke). It draws every picture of `assets/` under the same file name, with the drawings and months of `golden/inputs.json` and the recipes of `assets/cloth-data.mjs` (`TILES`, `RUBANS`), and a page that sets each beside the approved one.
- [ ] **Step 2:** Run `npm run pictures --workspace=@pbbls/cloth -- build/pictures`. Expected: 30 pairs: 4 sands, 5 pieces of cotton with their patches laid on, 21 patches. Three differences are meant: the approved sands show their stones; a gold scallop (`"or"`) loses its metal sheen; `e-palier4` had twenty rays and `e-dur-coin` a shape that was dropped (draw it round).
- [ ] **Step 3:** Look at every pair at full size: same furrows and faint ring, same weave, hem, thread and letters, same shadows. Fix the port, never the values. No vertical line where columns meet (draw the six-person band a second time in one column and compare: at most 1 level of difference).
- [ ] **Step 4:** Measure contrast on the finished six-person band, day and night: the letters' mean colour against the cloth within 3 points. Expected: at least 4.5 to 1. The page prints it.
- [ ] **Step 5:** Write `CLAUDE.md` (what each file is, the commands, "never tune cloth in an app"). Run `build`, `test`, `generate`, `check`. Expected: green.
- [ ] **Step 6:** Commit `feat(core): draw the cloth in a browser`. **Send the maintainer the page of pairs before part 1b.** Open the PR of part 1a.

---

## Part 1b · The iPhone draws

Notes from part 1a:

- Every cloth pass keeps row 0 at the top, so Metal uses the same vertex flip (−1) for all of them, unlike the stones' `light`.
- One names texture and one uniform buffer per column, since all columns share one command buffer.
- Bind a one-pixel texture where `thread`, `outline` or `letters` is null.
- The final reduction uses the drawn size, not the texture's.
- Without JIT on the Mac, the full month's ring takes about 28–33 ms, the typical one 8–10 ms, and the most crowded golden month about 34.
- The night contrast is 4.89 for a limit of 4.5: measure it again with Core Text.
- `CLOTH_VERSION` does not count `scripts/` nor the stones' translator: a change only to those needs an app-side suffix, as for the stones.

### Task 6: The iPhone's copy

**Files:**
- Create: `packages/cloth/scripts/ios/{entry,bundle,jsc-driver}.ts`, `scripts/check-jsc.ts`; test `scripts/ios/entry.test.ts`
- Modify: `packages/cloth/scripts/outputs.ts`
- Generated: `apps/ios/Pebbles/Features/Cloth/Engine/Shaders/{ClothShared.h,ClothVertex.metal,cotton.metal,patch.metal,sand.metal}`, `apps/ios/Pebbles/Resources/Cloth/{cloth.js,cloth-version.json}`

**Produces,** the globals of `cloth.js`:

| Function | Gives |
|---|---|
| `clothPlan(job: string)` | the `Plan` without its bytes; `job` is `{ piece, density, night }`; throws unless `density` is above 0 |
| `clothUniforms(column: number)` | `ArrayBuffer`, the bytes of `ClothUniforms` for that column of the last plan |
| `clothThread()`, `clothOutline()` | `ArrayBuffer` of the last plan, or `null` |
| `clothRing(pebbles: string)` | `ringOf` |
| `clothRow(row: string)` | `rowOf` |
| `clothTongues()` | `TONGUES` |
| `clothFlat(piece: string, night: boolean)` | `{ cloth, thread, hem, threadRadius, outline }` for the flat stand-in, a stroke twice `threadRadius` wide; colours as three numbers 0..1, `outline` the patch's edge as points |

- [ ] **Step 1:** Write the failing test: the packed uniforms of the five cotton pieces equal the web renderer's, number by number within `1e-5`; no GLSL is left in `cloth.js`; every resource name differs from the stones' (`layout`, `version`), since the app's bundle is flat.
- [ ] **Step 2:** Run it. Expected: FAIL. Implement with the tools of Task 1, then run `generate`. Expected: PASS and `outputs are fresh`.
- [ ] **Step 3:** Compile the shaders with `xcrun -sdk iphoneos metal -std=metal3.0 -mios-version-min=17.0 -c`. Expected: no error.
- [ ] **Step 4:** `npm run jsc --workspace=@pbbls/cloth` runs `cloth.js` in the Mac's JavaScriptCore with `--useJIT=false`, holds the ring to `golden/ring.json` and fails when a plan takes over 40 ms (60 at first). Expected: every input passes.
- [ ] **Step 5:** Commit `feat(core): write the iphone's copy of the cloth`.

### Task 7: The engine in Swift

**Files:**
- Create: `apps/ios/Pebbles/Features/Cloth/Engine/{ClothJob,ClothScript,ClothPainter,ClothEngine,ClothLetters}.swift`
- Test: `apps/ios/PebblesTests/Cloth/{ClothGolden,ClothEngineTests,ClothLettersTests}.swift`

**Produces:**

```swift
struct ClothJob: Encodable, Hashable, Sendable {
    let piece: ClothPiece          // an enum whose JSON is the package's `Piece`
    let names: [ClothName]         // drawn by the app, so part of the picture's name
    let density: Double
    let night: Bool
}
struct ClothName: Encodable, Hashable, Sendable { let text: String; let centre: Double; let size: Double }

protocol ClothPainting: Sendable {
    func paint(_ job: ClothJob) async throws -> CGImage
    func close()
}
final class ClothEngine: ClothPainting, @unchecked Sendable {
    static func open(bundle: Bundle = .main) async throws -> ClothEngine
    func paintMeasured(_ job: ClothJob) async throws -> (picture: CGImage, timings: ClothTimings) // script, letters, gpu, cpu
}
enum ClothError: Error { case unavailable, interrupted, script(String), gpu(String) }

enum ClothLetters {
    static func sewn(_ name: String, size: Double, widest: Double = 120) -> String // emoji out, then an ellipsis
    static func width(_ text: String, size: Double) -> Double
    // Each name is written once, then copied in each column's slice. `strip` is the names' place in the picture,
    // in points, `pad` included; `perPoint` is the column's `uPerPoint`, twice the density.
    static func written(_ names: [ClothName], strip: CGRect, perPoint: Double) -> [Written]?
    // One column's slice: 8-bit coverage, row 0 at the top, exactly `slice` pixels, one texel a drawn pixel.
    // `slice` is the plan's `Column.letters`, in the same pixels. Never one mask a band.
    static func mask(_: [Written], slice: CGRect) -> ClothMask?
}
```

- One serial queue, one block a picture, as `StoneEngine`. Every column goes into one command buffer and reuses the working textures; the picture is a shared `rgba8Unorm`, premultiplied sRGB.
- `.interrupted` is `MTLCommandBufferError.notPermitted`.

- [ ] **Step 1:** Write the failing tests:
  - `drawsEveryPiece`: a band, both tongues, a patch at each stitching and a sand have the size of their plan; a pixel in the cloth is opaque, the corner is clear, no colour is above its alpha.
  - `drawsBareCloth`: a band whose drawing is empty or broken gives a picture.
  - `columnsLeaveNoSeam`: in a twelve-person band, the mean difference between the two pixel columns on each side of a join is no more than 2 times that of their neighbours, since a thread of the cloth falls on one join at night.
  - `columnsAgree`: the same band made 200 points longer is cut elsewhere and gives the same pixels within 1 level. It is the strict test, the one that holds the joins: the one above still passes with columns two pixels off.
  - `followsTheStitching`: the four stitchings give four different pictures; two runs of one job give the same bytes.
  - `writesDifficultNames`: for `"Grand-Maman"`, `"Nguyễn Thị Ánh"`, `"محمد"`, `"Åsa"` and forty `"W"`, the mask of a slice as wide as the band is not empty and its outer rows and columns are clear, and two slices that overlap hold the same bytes where they do; `sewn("Léa 🌸")` is `"Léa"`; `sewn("🌸")` is `""` and a band with it still draws.
- [ ] **Step 2:** Run `xcodebuild test` on the private simulator with `-only-testing:PebblesTests/ClothEngineTests -only-testing:PebblesTests/ClothLettersTests`. Expected: FAIL to compile.
- [ ] **Step 3:** Implement. The font is `YsabeauFace.uiFont(size:weight:600, italic:false, features:[])`; Core Text falls back by itself for other scripts. The mask adds the 0.35-point round stroke of the boards.
- [ ] **Step 4:** Run the tests. Expected: PASS. Commit `feat(ios): draw cloth with metal`.

### Task 8: The lab page and a first reading

**Files:**
- Create: `apps/ios/Pebbles/Features/Cloth/Debug/{ClothBenchView,ClothBench,ClothBenchFigures,ClothBenchInputs,ClothBenchPictures}.swift`
- Modify: `apps/ios/Pebbles/Features/Profile/Sheets/SettingsSheet.swift` (one more row in the developer section)

- [ ] **Step 1:** Build the page, all in `#if DEBUG` and verbatim text: the approved pieces drawn by the phone, a light and dark switch, a density label, and **Measure**. `--cloth <token>` opens the page and measures at launch only in the separate bench app, as the stone bench does; in Pebbles it opens from Settings. Inputs come from `golden/inputs.json`, copied to Documents with `devicectl`, never bundled.
- [ ] **Step 2:** Measure, in one cold launch, to `Documents/cloth-figures.json`: opening the engine, the first of each kind, then the median and worst of twenty for: the cover's band, bands of six and twelve people, six copies of the densest drawing, a patch of radius 31 and 60, both tongues, the three sands. Also peak memory above rest (`StoneBenchMemory`) and memory 1 s after closing.
- [ ] **Step 3:** Run it on the maintainer's iPhone 15 in a Release-optimised build that keeps `DEBUG`. Copy the figures and the pictures back.
- [ ] **Step 4:** Compare the pictures with the web's from Task 5 by eye. Compare figures with the limits. **If one is missed, stop here and show them**, with the cause found by the split script / letters / GPU / CPU. Never lower the drawing's quality without the maintainer.
- [ ] **Step 5:** Write the figures in this plan. Commit `feat(ios): a lab page for the cloth`. Open the PR of part 1b.

**First reading, iPhone 15, iOS 26.6.1, density 3, 2026-12-30.** A Release bench app, installed afresh each time: three runs by day and one by night. Milliseconds of drawing, lowest and highest of the four; opening the engine (19 to 30 ms, once, right after an install) and placing the names come on top.

| | First | Worst of twenty more |
|---|---|---|
| Cover's band, compiling its shaders | 82–103 | 25–30 |
| Six people | 46–65 | 42–45 |
| Twelve people | 71–124 | 47–61 |
| Patch of radius 60 | 25–33 | 13–14 |
| Tongues | 12–18 | 11–18 |
| Ordinary month's sand | 45–51 | 29–31 |
| Full month's sand | 91–98 | 73–74 |
| Peak memory above rest | 32–34 MB | |

- Before the two fixes (faster ring, smaller columns and one copy of the picture): full sand 132–144 first, 111–113 worst; memory 62–70 MB. The 31 pictures are the same to the byte.
- The 124 of the twelve people came once, with 81 ms of GPU where the other runs had 31 to 38; not explained. The next highest is 91.
- With opening and placing, a user waits 107 to 138 ms for the very first band after an install, and 98 to 106 for the full sand. A sand drawn first after an install also compiles its shaders, about 30 ms more.
- The names' contrast with Core Text: 6.54 by day, 5.02 by night.

---

## Part 1c · The pictures are kept

Notes from part 1b:

- The store's name for a picture needs, besides the engine's version, a hand-raised revision for the Swift letters, the painter and the font (as `StonePictureKey.revision`). Encode the job with `.sortedKeys`; a job that does not encode is not kept.
- `bytesPerRow` can exceed width × 4: count memory with it. A band of 1,130 points is 6.7 MB, one of 2,800 is 16.5 MB. Past about 5,400 points the engine always refuses: flat cloth, no retry.
- `close()` lets queued paints finish and later ones throw `.unavailable`: open a new engine. `.interrupted` means draw again; `CancellationError` is neither. One asker leaving must not cancel a shared drawing.
- Sign-out closes the engine too: its script keeps the last plan and up to 64 drawings. Drop a paint under way by epoch. Log cloth errors as `.private`.
- A cloth engine and a stone engine open together were not measured; the cover needs both.
- `paint` returns no pad (12, patch 10, sand 0), which `ClothView` needs: return it with the picture. The bench reads it through a second context: not a model.
- Swift cannot call `clothFlat`, `clothRow`, `clothRing` or `clothTongues` yet, and `open` fails whole without Metal, when the flat cloth is needed. The script loads off the main thread, so the first frame has no colours: consider generating the flat colours and tongue sizes as `ClothLettering.swift` is. `clothFlat` must also say how the glyph is placed.
- A band with `ends: false` is cloth through its side padding. Size the view from the piece, not the picture. `ClothLetters.sewn` measures text: do not call it in a view's `body`.
- Add a patch cut in two columns to the joins' test.

### Task 9: The store and the queue

**Files:**
- Create: `apps/ios/Pebbles/Features/Cloth/Pictures/{ClothPictureStore,ClothPictures}.swift`
- Modify: `apps/ios/Pebbles/Services/SignedOutPurge.swift`, `apps/ios/Pebbles/PebblesApp.swift`
- Test: `apps/ios/PebblesTests/Cloth/{ClothPictureStoreTests,ClothPicturesTests}.swift`, `SignedOutPurgeTests.swift`

**Produces:**

```swift
final class ClothPictureStore: @unchecked Sendable {
    init(root: URL, version: String, limit: Int = 40 * 1024 * 1024)
    var epoch: Int { get }
    func read(_ job: ClothJob) async -> CGImage?
    func write(_ image: CGImage, for job: ClothJob, epoch: Int) async
    func clear()
}
@MainActor @Observable final class ClothPictures {
    static let shared: ClothPictures
    init(open: @escaping @Sendable () async throws -> any ClothPainting, store: ClothPictureStore,
         sleep: @escaping @Sendable (Duration) async throws -> Void = { try await Task.sleep(for: $0) })
    func look(_ job: ClothJob) -> CGImage?          // memory only
    func picture(_ job: ClothJob) async -> CGImage? // memory, device, then drawn; nil when it cannot be
    func setPaused(_ paused: Bool)
    func forget()
}
```

- Files: `{caches}/cloth/{version}/{sha256 of the job}.cloth`, raw pixels in LZFSE since 2026-12-30 (HEIC and PNG first, see Task 11), and `index.json` (`name → bytes, turn`). Another version's folder goes at the first write. An unreadable index is rebuilt from the folder.
- Between a sign-out and the next session nothing is read, drawn or kept, since names are sewn in the pictures. The next drawing waits while more than 4 MB of pictures are being saved.
- Memory holds 24 MB. Two asks for one job share one drawing. The engine closes after 20 s with nothing to draw.

- [ ] **Step 1:** Write the failing tests: `readsBackWhatItWrote`; `dropsTheLeastRecentlyUsed` (limit of three pictures, the first read again, a fourth written: the second goes); `rebuildsABrokenIndex`; `anotherVersionIsNeverRead`; `drawsAJobOnce` for two asks at once; `backgroundIsNotAFailure` (paused in the middle: the ask waits and gets its picture on return); `signOutDropsWhatIsUnderWay` (`forget()` during a drawing: nothing in memory or on disk); `closesAtRest`; and the purge test asks the cloth too.
- [ ] **Step 2:** Add `theSandSurvivesTheStore`: laid on the paper, day and night, what is read back is the drawn picture, to the byte. (At first 3 levels were allowed: HEIC moved the sand by up to 66.)
- [ ] **Step 3:** Run them. Expected: FAIL. Implement. Expected: PASS.
- [ ] **Step 4:** Commit `feat(ios): keep the pictures of the cloth`.

### Task 10: The view and its flat stand-in

**Files:** Create `apps/ios/Pebbles/Features/Cloth/{ClothView,ClothFlat}.swift`; test `apps/ios/PebblesTests/Cloth/ClothFlatTests.swift`. Modify the lab page to use them.

**Produces:** `ClothView(piece: ClothPiece, names: [ClothName] = [])`: its size is the cloth's, its shadow falls outside, it is hidden from VoiceOver, and it reads night and density from the environment. `ClothFlat` draws the same shape with a flat cloth, the glyph as strokes twice `threadRadius` wide, and the names as text.

- [ ] **Step 1:** Write the failing tests: the flat band, tongue and patch are not blank and match the drawn picture's outline within 2 points; with an engine that never opens, the view keeps the flat cloth; when the night changes, the last picture stays until the next is ready.
- [ ] **Step 2:** Run them. Expected: FAIL. Implement, the picture asked for in `.task(id:)`. Expected: PASS.
- [ ] **Step 3:** Commit `feat(ios): flat cloth while the picture is drawn`.

### Task 11: The figures, then close

**Files:** Modify this plan, `docs/decisions/log.md`, `apps/ios/CLAUDE.md` (one section of two lines, beside Stones).

- [ ] **Step 1:** Add to the bench: the store's write, its read (median and worst of twenty) for each picture, and the size of each file. Run it on the iPhone 15.
- [ ] **Step 2:** Weigh the download: build the app before and after with the same settings, compress both `.app` with `ditto -c -k`, and compare. Expected: under 1 MB.
- [ ] **Step 3:** Fill the table below. A miss stops the work, as in Task 8.

| | Limit | Measured |
|---|---|---|
| Six-person band, worst | 100 ms | 54 ms |
| Patch of radius 60, worst | 100 ms | 37 ms |
| Full month's sand, worst | 100 ms | **113 ms**, accepted by the maintainer on 2026-12-30 |
| Slowest of them from the cache | 10 ms | 5.3 ms (a band of twelve: 7.9 ms) |
| Peak memory above rest | 40 MB | 33 MB |
| Added to the download | 1 MB | 0.22 MB (13,550,768 bytes zipped before, 13,770,615 after) |

iPhone 15, iOS 26.6.1, density 3, 2026-12-30: two runs by day and one by night. The 31 pictures are those of part 1b, to the byte.

- **The sand's miss does not come from this part.** The code of part 1b, measured on the same phone minutes later, gave 104 ms, against 73–74 the evening before. The slow one is always the first of the twenty, after a pause of one second: its script takes 91 ms, against a median of 46. Bands and patches show the same. The processor probably slows down at rest; this is not proven.
- **Count about 110 ms for a full sand**, not 74, since an app draws it after a rest. It is drawn once, then read in 5 ms.
- A read's file was just written, so iOS may still have held it: after a restart it may be slower.

- [ ] **Step 4:** Run the full iOS suite, `lint`, and `check` in both packages. Expected: green.
- [ ] **Step 5:** Add the decision log entry: one engine for cloth, D3, D5 and D6. Commit `docs(core): the cloth's figures and rules`. Open the PR of part 1c.
- [ ] **Step 6:** The maintainer looks at the lab page on the phone, light and dark, and outdoors for the faint ring. Their yes opens part 2, the cover.

## For part 2, the cover

- **Ask early.** A full sand takes about 110 ms. The first frame after a launch is always flat, and a sand's flat cloth is empty: ask for the pictures before the cover opens. `ImageRenderer` runs no task, so a shared image awaits `ClothPictures.picture(_:)` first. The order is first asked, first drawn.
- **Lists.** Each `ClothView` holds its picture, and every delivered picture runs every `ClothView` body again: use lazy containers, and measure.
- **Set the 40 MB store again.** A cover is about 2.3 MB: twelve months take about 28 MB in one light, 55 MB in both.
- **Time a drawing that waits for a save.** The save runs at `.utility`. Saving and drawing at once is unmeasured: by reading alone, a band of about seven people could reach 41 MB beside a drawing.
- **Cloth and stones on one screen** are unmeasured together. Each has its own engine.
- **Check by hand:** sign out, sign in, open the lab's gallery; Color Copied Images; VoiceOver skips the cloth and taps go through it.

## For the band that scrolls

Seen by the maintainer on the iPhone 15, 2026-12-30, in the lab's gallery. The rest of the gallery is approved.

- **No gap at the ends.** iOS lets a scroll run past its end and spring back, which pulled the band's end into the screen. The cloth is now offset by the overshoot, so its end stays on the screen's edge.
- **It settles on a person**, decided by the maintainer on the phone the same day. Everyone has a stop, always at the same place at the start of the screen; whoever is too near the end is seen from the end's own stop. Never move or drop a stop to keep someone cut at the far edge: two people of the band of twelve lost theirs that way.
- Both are in the lab, `Features/Cloth/Debug/ClothBandScroll.swift`. The real band takes them out of `Debug/`, and the lab's switch goes.

## Not in this part

The ring's stones, the band's scrolling, the tongue's place on the screen, large text, VoiceOver phrases, Android and the web's public profile: each belongs to the part that shows it. The package's renderer already serves the web.
