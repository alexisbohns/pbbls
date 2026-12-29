# The new stones on iOS (Stack 3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every pebble on the iPhone is drawn as its new stone, the same one the web draws, and the opened pebble's light follows the phone.

**Architecture:** `@pbbls/stones` generates what the phone needs: Metal shaders, one layout script run in JavaScriptCore, the fields. A small Swift engine runs the script and the passes off the main thread and gives a picture. Pictures are kept on the device and served to one SwiftUI view, which shows the flat outline while it waits. Only the opened pebble draws live.

**Tech Stack:** TypeScript and esbuild-wasm (generator), Metal, JavaScriptCore, CoreMotion, SwiftUI iOS 17, Swift Testing.

**Spec:** `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md` (N1 to N12). Parent plan, with the web's lessons: `docs/superpowers/plans/2026-12-25-new-stones-in-the-apps.md`. Issue: #1900.

## The stack

| Part | Branch | PR title | Seen by people |
|---|---|---|---|
| 1 · Tasks 1–3 | `feat/1900-ios-stones-generated` | `feat(core): the iphone's copy of the stone engine` | no |
| 2 · Tasks 4–5 | `feat/1900-ios-stones-engine` | `feat(ios): draw a new stone with metal` | no |
| 3 · Tasks 6–7 | `feat/1900-ios-stones-pictures` | `feat(ios): keep the pictures of the stones` | no |
| 4 · Tasks 8–10 | `feat/1900-ios-stones-screens` | `feat(ios): every pebble wears its new stone` | **yes** |
| 5 · Task 11 | `feat/1900-ios-stones-light` | `feat(ios): the light of the opened pebble` | yes |
| 6 · Task 12 | `feat/1900-ios-stones-cleanup` | `chore(ios): remove what the old stones left` | no |

Every merge to `main` touching `apps/ios/` ships to TestFlight. Parts 1 to 3 may merge as they are ready; parts 4 to 6 merge together, after the signed-in pass. Each merge needs the maintainer's own yes.

## What is already known

- Tried 2026-12-27 on today's shaders: all nine materials and the shared geometry pass translate and compile for iOS 17. The library is 0.7 MB. The bench's generator needed three additions (Task 2). The working copy is `~/Documents/project/pbbls/stone-atelier-2026-12-24/phones/ios/gen/glsl2msl-2026-12-27.mjs`; the bench engine is beside it, in `app/Sources/Engine.swift`.
- iPhone 15, before the shaders were lightened: preparing nine materials 10 to 13 s, a 44 pt stone 3 to 25 ms, peak 89 MB. Not measured since. Preparing them a second time was never measured.
- The layout script in JavaScriptCore without its compiler, on the Mac: 189 ms on average over the golden stones, about 60 ms without the four slowest. The slowest are 4.8 s (malachite, `endless`), 2.0 s (malachite, `hatched`), 1.3 s (hot crack, `scribble`) and 0.7 s (malachite, `scribble`). This, not the drawing, may be the cost on the phone. Those figures are from before Task 1. After it, on the Mac at rest: about 50 ms on average, under 0.7 s at worst.
- The new outlines have the same proportions as today's frames (337×270, 350×350, 335×400), so no layout moves.

## Decisions this plan takes

- **D1. The script returns finished bytes.** It packs the uniforms of every pass; Swift copies them and overwrites only the lean. No material, palette or rule is written in Swift.
- **D2. The arithmetic now inside `StoneRenderer.draw` moves to one pure function** that the web and the phone both call. Pictures do not change, but the engine's version does: web visitors' kept pictures are drawn again once.
- **D3. The valence picker and the grey outline keep today's painter** (N11: unchanged). `LitStonePainter` therefore stays in the app for those two. Part 6 removes only what loses its last caller.
- **D4. The success step keeps its ceremony without the carving act.** `StoneCeremonyTimeline` already has that path (`carves: false`). The spark that closes the carving goes with it. The hero is the finished stone; its birth comes in Stack 5, with the light at the end of the ceremony.
- **D5. Low Power Mode keeps the picture** and only stops the light. A still picture costs nothing; today's flat drawing goes.
- **D6. No size limit on the kept pictures.** Sorting them by age needs a file-date API that must be declared to Apple; the system already clears Caches. The former engine version's folder is deleted.

## Global Constraints

- iOS 17 APIs only, no `if #available`. `@Observable`, Swift Testing, `os.Logger`, never `print`. Colours through `Color.pebbles.<role>`.
- Full 32-bit floats in the shaders, never `half`. Final reduction: **one bilinear tap**, as the web's canvas does.
- Detail classes come from the script: 44 up to 40 pt shown, 96 up to 140, else 240. `displayed` is the longest side in points, rounded to a whole point.
- Density: the screen's scale, at most 3. Picture side: 1.5 × `displayed`.
- Generated files are never edited by hand: `npm run generate --workspace=@pbbls/stones`.
- `golden/stones.json` never changes in this stack.
- Nothing runs at rest: no timer, no display link, no graphics memory held after 20 s of rest.
- No new user-facing string. No new permission. No `mach_absolute_time`, `systemUptime` or file dates (`verify:privacy` fails). PR bodies say `Data safety: no change`.
- Tests run on a simulator and a `-derivedDataPath` private to this worktree. After `xcodegen generate`, delete that build folder before trusting a build.
- Android's stack may be running: `packages/stones/scripts/outputs.ts` is the one shared file. Task 1 must land before Android ports the layouts.

## Review Focus

1. **The app goes to the background while stones are drawn.** iOS refuses the graphics work: the stone is drawn again on return, never marked as failed. Task 6, `backgroundIsNotAFailure`.
2. **Sign-out while a stone is being drawn.** Its picture is not written for the next account. Task 6, `signOutDropsWhatIsUnderWay`.
3. **A very dense personal sign.** Other stones do not wait seconds behind it. Task 1's limit, checked on the phone in Task 5.
4. **A new pebble in the success step whose material was never prepared.** No flash of an outline in the middle of the ceremony. Task 10, `heroWaitsThenStarts`.
5. **The theme changes, or a sign or collection changes.** The new picture replaces the old one without a blank in between. Task 7, `keepsTheLastPictureWhileTheNextIsDrawn`.

---

## Part 1 · The iPhone's copy of the engine

### Task 1: Bound the layout of dense signs

**Files:** Modify `packages/stones/src/concepts/{malachite,hot-crack}.ts`, and `src/glyph-layout.ts` if the profile points there. Test: `scripts/check-golden-jsc.ts`.

**Produces:** the same numbers, sooner. No signature changes.

- [x] **Step 1:** Make `golden:jsc` fail when a layout takes over 1000 ms. Allow a budget from the environment (`STONES_LAYOUT_BUDGET_MS`) for slower machines. Run it. Expected: FAIL, naming `malachite endless`, `malachite hatched`, `hot-crack scribble`.
- [x] **Step 2:** Time each function of those two layouts, one at a time. Expect a nearest-segment search repeated for every ring point.
- [x] **Step 3:** Skip what cannot win (a grid or bounding boxes over the segments), keeping exact results. Never sample or round: that would move approved stones.
- [x] **Step 4:** Run `npm run golden:jsc --workspace=@pbbls/stones`. Expected: `66 stones agree`, all under 1000 ms. Run `npm run test --workspace=@pbbls/stones` and `git diff --exit-code packages/stones/golden`. Expected: green, no diff.
- [x] **Step 5:** Commit `fix(core): lay out dense signs in under a second`.

If the limit cannot be reached with identical numbers, stop and report.

### Task 2: Metal shaders from the package

**Files:**
- Create: `packages/stones/scripts/ios/metal.ts` (translation), `scripts/ios/uniform-table.ts` (the one list of uniforms), `scripts/ios/metal.test.ts`
- Modify: `packages/stones/scripts/outputs.ts`
- Generated: `apps/ios/Pebbles/Features/Path/Stone/Engine/Shaders/{StoneShared.h,StoneVertex.metal,geometry.metal,<nine materials>.metal}`

**Produces:**
- `UNIFORMS: ReadonlyArray<{ name: string; type: "float" | "int" | "float2" | "float3" | "float4"; count: number }>`, used by the header and by Task 3's packer
- `metalFiles(): ReadonlyMap<string, string>`
- Shader functions: `stone_vertex`, `stone_glyph`, `geometry_shared`, `stone_reduce`, and `<material>_bake`, `<material>_light` with dashes as underscores

- [x] **Step 1:** Write the failing tests in `metal.test.ts`:

```ts
it("translates every material, without a GLSL word left", () => {
  const files = metalFiles()
  for (const id of Object.keys(CONCEPTS)) {
    const text = files.get(`${id}.metal`) ?? ""
    expect(text).toContain(`${id.replaceAll("-", "_")}_bake`)
    expect(text).not.toMatch(/\b(u?vec[234]|ivec[234]|mat[23]|texelFetch|gl_FragCoord|half[234]?)\b/)
  }
})
it("refuses a uniform the table does not know", () => {
  expect(() => toMetal("uniform float uNew;void main(){}", "x", "light")).toThrow(/uNew/)
})
```

- [x] **Step 2:** Run `npm run test --workspace=@pbbls/stones`. Expected: FAIL, module not found.
- [x] **Step 3:** Port the working copy to TypeScript. Its three additions to the bench's version: `uProbe` and `uFrom` (always 0) with the four probe textures; `gl_FragCoord` as the vertex's position; constant tables lifted out of the struct to `constant T NAME[n] = {…};` (malachite's `MAL`). Add `stone_reduce`, one bilinear tap.
- [x] **Step 4:** Add the files to `outputs.ts`. Run `generate`, then `check`. Expected: `outputs are fresh`.
- [x] **Step 5:** Compile each file with `xcrun -sdk iphoneos metal -std=metal3.0 -mios-version-min=17.0 -c`, in parallel. Expected: 11 files, no error. Then build the app once.
- [x] **Step 6:** Commit `feat(core): write the stones' metal shaders`.

### Task 3: The layout script and its bytes

**Files:**
- Create: `packages/stones/src/stone-frame.ts` (D2), `packages/stones/scripts/ios/entry.ts`, `scripts/ios/pack.ts`, `scripts/ios/pack.test.ts`
- Modify: `packages/stones/src/renderer.ts` (calls `stoneFrame`), `scripts/outputs.ts` (bundling is asynchronous), `packages/stones/CLAUDE.md`
- Generated: `apps/ios/Pebbles/Resources/Stones/{layout.js,fields-v2.bin,version.json}`

**Produces:**
- `stoneFrame({ px, displayed, dpr, extent, supersample, half }): { width; height; lightWidth; lightHeight; window: BakeWindow; aa: number; density: number }`
- Globals of `layout.js`, the whole contract with Swift:

| Function | Gives |
|---|---|
| `stonesOpen(fields: ArrayBuffer)` | nothing; throws on a wrong length |
| `stonesMaterial(inputs: string)` | the material's id |
| `stonesPlan(job: string)` | `{ material, outline, sign, signSide, bake: {width, height}, light: {width, height}, picture, leanOffset }`; `job` is `{ inputs: PebbleInputs, density, night }`; throws unless `density` and `inputs.displayed` are above 0 |
| `stonesPass(name)` | `ArrayBuffer` of the last plan: `sign`, `matter`, `right`, `left`, `up`, `down`, `geometry`, `light` |
| `stonesField(outline)` | `ArrayBuffer`, 256² pairs of floats |
| `stonesSign(key)` | `ArrayBuffer`, 8 floats a segment: ends, along, two unused |
| `stonesOutline(inputs: string)` | `{ points, colour }` for the flat outline |

- The script keeps the buffer given to `stonesOpen`: its bytes must live as long as the context.
- Only the last plan answers `stonesPass`: copy its passes, its field and its sign before the next plan.
- `version.json`: `{ "engine": ENGINE_VERSION }`, read without opening the engine.

- [x] **Step 1:** Write the failing tests: `stoneFrame` gives the sizes the renderer gives today for `displayed` 34, 56, 96, 240 at density 3; every packed field sits at the offset of the Metal struct (a `float3` takes 16 bytes); every golden stone's packed `uSeed`, `uGs`, `uGbox`, `uData` equal `golden/stones.json` within `1e-5`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement. `layout.js` is bundled with esbuild-wasm: `iife`, minified, target `safari17`, no reveals.
- [x] **Step 4:** Draw the golden pictures before and after (`golden:pictures`). Expected: byte-identical. Run the web's stone tests and `npm run build --workspace=@pbbls/web`. Expected: green.
- [x] **Step 5:** Run `generate`, `check`, commit `feat(core): write the stones' layout script for ios`.
- [x] **Step 6:** Open the draft PR of part 1 (#1903).

---

## Part 2 · The engine on the phone

### Task 4: `StoneEngine`

**Files:**
- Create under `apps/ios/Pebbles/Features/Path/Stone/Engine/`: `StoneJob.swift`, `StoneScript.swift` (JavaScriptCore), `StoneFields.swift` (gunzip), `StoneEngine.swift` (Metal)
- Test: `apps/ios/PebblesTests/Stone/Engine/{StoneScriptTests,StoneEngineTests}.swift`

**Produces:**

```swift
struct StoneInputs: Codable, Hashable, Sendable {
    let positiveness: Int
    let intensity: Int
    let families: [String]          // category slugs, main first
    let strokes: [GlyphStroke]?
    let pebbleId: UUID              // encoded in lower case
    let displayed: Int
}
struct StoneJob: Hashable, Sendable { let inputs: StoneInputs; let density: Double; let night: Bool }
enum StoneEngineError: Error { case unavailable, interrupted, script(String), gpu(String) }
final class StoneEngine: @unchecked Sendable {      // one serial queue, .userInitiated
    static func open() async throws -> StoneEngine  // .unavailable without Metal
    func material(_ inputs: StoneInputs) async throws -> String
    func prepare(material: String) async throws     // builds its two pipelines
    func paint(_ job: StoneJob) async throws -> CGImage
    func close()
}
```

`.interrupted` is the background refusal (`MTLCommandBufferError.notPermitted`); the caller draws again.

**Outside the bytes.** What Swift decides or binds itself:

- `stone_vertex` takes `StoneUniforms` at vertex buffer 0 and `flip` (a float) at vertex buffer 1. `flip` is -1 for `sign`, `matter`, the four probes and `geometry`; +1 for `light` and `stone_reduce`.
- `stone_reduce` needs `StoneUniforms` at vertex buffer 0 too, and the target's size in pixels (`float2`) at fragment buffer 0.
- The translated passes take `StoneUniforms` at fragment buffer 0. A texture's index is its place in `TEXTURES` (`scripts/ios/uniform-table.ts`).
- The outline's field makes two textures: `rg32Float` for the bake, read cell by cell; `rg16Float` for the light, filtered.
- Relief, matter and geometry are `rgba16Float`; the probes are `rg16Float`.
- `stone_glyph` takes the segment count (bytes / 32) as an `int` at fragment buffer 0, and the segments at buffer 1.
- Without a sign, skip the `sign` pass but still bind a texture as `tGlyph`: the web binds the filtered field.
- The three resources sit at the root of the app bundle.
- The serial queue covers the whole sequence: the plan and every copy from it.
- `goldenNumbers` compares with `Float(expected)`: seeds reach 991, where a 32-bit float is good to about 6e-5.
- `golden:jsc` runs on a Mac only and is not in CI: `goldenNumbers` is what runs `layout.js` there.

- [x] **Step 1:** Write the failing tests: `goldenNumbers` (the bundled script against `packages/stones/golden/`, read through `#filePath`, within `1e-5`; the three drawings made by code, `rain`, `endless` and `longwinded`, stay with `golden:jsc`, so 63 stones); `fieldsHaveTheirLength`; `versionMatches`; `paintsAStone` for each material (right size, opaque in the middle, transparent in the corner), skipped when `MTLCreateSystemDefaultDevice()` is nil.
- [x] **Step 2:** Run with `-only-testing:PebblesTests/StoneScriptTests -only-testing:PebblesTests/StoneEngineTests`. Expected: compile failure.
- [x] **Step 3:** Implement from the bench engine. Differences: one shared geometry pass fed by four probe draws of the matter (`rg16Float`); the sign's distance drawn on the phone (512², `rg16Float`); reduction by `stone_reduce`; shared textures only for the final picture. The nine outlines are unpacked on demand. Keep 12 signs. Free the bake after each stone. A thrown JavaScript exception becomes `.script`.
- [x] **Step 4:** Run the tests, SwiftLint and `npm run verify:privacy --workspace=@pbbls/ios`. Expected: green.
- [x] **Step 5:** Commit `feat(ios): draw a new stone with metal`.

### Task 5: Prove it on the iPhone 15 (gate)

**Files:** Create `Pebbles/Features/Path/Stone/Debug/StoneBenchView.swift` (`#if DEBUG`, in Settings → Developer beside the object lab).

It draws those 63 golden stones on the phone (their files copied to the app's Documents with `devicectl`, never bundled), writes PNGs and timings to Documents, and shows the nine materials at 34, 44, 56, 96 and 240 pt, light and dark.

- [ ] **Step 1:** Run it on a Release build with the phone unlocked: first launch, second launch, and after a reboot. (Launches done 2026-12-27, in a separate bench app: the view is not in a Release build of Pebbles. The reboot is left.)
- [x] **Step 2:** Draw the same ones with `golden:pictures` at the phone's density and compare inside the stone.

| Measure | Goes on if | iPhone 15, 2026-12-27 |
|---|---|---|
| Difference from the web, 63 stones | mean ≤ 0.3, 99 % ≤ 3 levels of 255 | worst mean 0.19, 99 % ≤ 2 |
| Layout, the 18 real signs | median ≤ 150 ms, none over 1 s | 14 ms, 0.36 s at worst |
| First stone of a material | ≤ 1.5 s | 0.22 to 0.57 s |
| The same, second launch | pipelines ≤ 100 ms; otherwise save them with `MTLBinaryArchive` | 1 to 3 ms |
| One 56 pt stone, layout apart | ≤ 30 ms | **32 ms**, nearly all on the GPU |
| Peak added memory, nine materials | ≤ 60 MB | 38 MB at 56 pt, **110 MB** at 240 pt |

- Priority: `.userInitiated`. At `.utility` a sign's layout took 106 ms (1.0 s at worst) and a first stone up to 1.6 s. Check in Part 4 that scrolling stays smooth.
- The densest drawing (`endless`) is laid out in 0.9 s, 2.4 s at `.utility`.
- In the background iOS refuses the work with `notPermitted`, every time (35 of 35).
- Freeing the probes before the light saved 5 MB: not kept.
- The maintainer approved the sheet of nine materials and the memory at 240 pt on 2026-12-28. Under 60 MB, the picture would no longer be the web's.

- [ ] **Step 3:** Put the figures in the parent plan and the PR. Send the maintainer one sheet: each material at list size on the dark theme, beside its larger self and the web's. **Wait for their word before Part 4.** Part 3 may go on.
- [x] **Step 4:** Commit `feat(ios): a bench for the new stones`. Open the draft PR.

---

## Part 3 · Pictures kept on the phone

### Task 6: The queue and the store

**Files:**
- Create under `Stone/Pictures/`: `StonePictureKey.swift`, `StonePictureStore.swift`, `StonePictures.swift`
- Modify: `Pebbles/Services/SignedOutPurge.swift`, `Pebbles/PebblesApp.swift` (scene phase)
- Test: `PebblesTests/Stone/Pictures/{StonePictureKeyTests,StonePictureStoreTests,StonePicturesTests}.swift`, `SignedOutPurgeTests.swift`

**Interfaces:**
- Consumes: `StoneEngine`, behind `protocol StonePainting: Sendable { func paint(_:) async throws -> CGImage; func prepare(material:) async throws; func close() }`, so tests use a fake
- Produces:

```swift
enum StonePicture { case waiting, failed, ready(CGImage) }
@MainActor @Observable final class StonePictures {
    static let shared: StonePictures
    func look(_ job: StoneJob) -> StonePicture          // memory only, never blocks
    func ask(_ job: StoneJob, away: CGFloat) -> StoneAsk // keep it while on screen; `move(away:)`, `cancel()`
    func prepare(for inputs: [StoneInputs])             // materials in use, once the asked stones are done
    func settled(_ job: StoneJob, within: Duration) async -> Bool
    func setPaused(_ paused: Bool)
    func forget()                                       // sign-out
}
```

- Store: `Caches/stones/<engine version>.1/<SHA-256 of the key>.heic`, quality 0.95 with alpha, atomic writes, an epoch as in `WrapDiskCache`. The key is every field of `StoneJob`, the strokes included.
- Memory: `NSCache`, 48 MB, counted in decoded bytes.
- The engine version does not count `scripts/`: a change there that moves a picture raises the `.1` suffix. Say so beside the constant in Swift.

- [x] **Step 1:** Write the failing tests. Key: changes with each input, not with the letter case of the id. Store: round trip keeps transparency within 2 levels; another version's folder is deleted at the first write. Queue, with the fake: `nearestFirst`, `oneAtATime`, `sameJobIsDrawnOnce`, `keptPictureIsNotDrawn`, `cancelledIsNotDrawn`, `backgroundIsNotAFailure`, `scriptErrorFailsThatStoneOnly`, `threeGpuErrorsInARowStopDrawing`, `signOutDropsWhatIsUnderWay`, `engineClosesAfterTwentySecondsOfRest`. Purge: `forget()` runs and the folder is gone.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement, using the web's `apps/web/lib/stones/pictures/stone-pictures.ts` as the reference for the rules. Not ported: the pause while scrolling and the storage's patience, which answer browser faults. Pause whenever the scene is not `.active`.
- [x] **Step 4:** On the phone, compare HEIC with PNG at 56 and 150 pt on both themes. Keep HEIC unless a halo shows or decoding takes over 3 ms.
  - iPhone 15, 2026-12-28: no halo and no difference seen on the nine materials at 56 pt, enlarged. Decoding takes 4.6 ms at 56 pt and 12.5 at 150, a third of PNG's weight.
  - HEIC is kept all the same: it is decoded off the main thread, and a list already kept scrolls without a late frame.
- [x] **Step 5:** Run the tests. Expected: PASS. Commit `feat(ios): keep the pictures of the stones`.

### Task 7: `StonePictureView`

**Files:** Create `Stone/Pictures/StonePictureView.swift`, `Stone/Pictures/StoneSilhouette.swift`. Modify `StoneBenchView.swift` (a scrolling list of 800 stones). Test: `PebblesTests/Stone/Pictures/StonePictureViewTests.swift`.

**Produces:** `StonePictureView(inputs: StoneInputs, size: CGSize)`: laid out at `size`, the picture centred at 1.5 × its longest side, unclipped, always left to right, hidden from VoiceOver. `inputs.displayed` is the longest side of `size`, rounded.

- [x] **Step 1:** Write the failing tests: `frameIsTheStones` (picture rect for 34×27.2, 44×44, 54×64.5), `silhouetteColourIsTheMainFamily`, `keepsTheLastPictureWhileTheNextIsDrawn`, `failedShowsTheSign`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement. `look` in `body`; `ask` on appear, cancelled on disappear; distance from the middle of the screen reported only while waiting. The picture replaces the outline without animation.
- [x] **Step 4:** Scroll the 800 stones on the phone in Release with nothing kept, with Instruments' hitches. Expected: no hitch over 33 ms. If one shows, split a stone's passes into separate command buffers, then measure again.
  - iPhone 15, 2026-12-28, by the bench's own scroll and not Instruments: five passes of 481 frames, none late. No split needed.
  - Stones ready on screen while it moves: 99.9 % once kept; with nothing kept, 90 % at reading speed and 5 to 17 % in a fast flick (all there 0.5 s after it stops).
  - Not seen by the bench: a finger's scroll, and hitches of iOS's own renderer. To check on the real screens.
- [x] **Step 5:** Commit `feat(ios): show a kept stone`. Open the draft PR.

---

## Part 4 · The screens

### Task 8: The second emotion reaches the stone

**Files:** Modify `MomentSummary.swift`, `MomentDetail.swift`, `MomentDetail+Seed.swift`, `MomentSummary+Detail.swift`, `EmotionPaletteService.swift`. Create `Stone/StoneInputs+Pebble.swift`. Test: `PathMomentDecodingTests.swift`, `MomentSummaryFromDetailTests.swift`, `StoneInputsTests.swift`.

**Produces:**
- `var secondaryEmotion: EmotionRef?` on `PebbleSummary` and `MomentDetail.Pebble`, from `secondary_emotion`
- `EmotionPaletteService.family(for: UUID) -> String?`, the category slug
- `StoneInputs(pebble: PebbleSummary, families: [String], displayed: CGFloat)`, and the same for `MomentDetail.Pebble`

- [x] **Step 1:** Write the failing tests with rows captured verbatim from `path_moments` and `v_moments_full`: a second emotion, an explicit null, no key at all. Also: summary → detail → summary keeps it; an unknown emotion is left out of `families`; the order is main, then second.
- [x] **Step 2:** Run them, expect FAIL. **Step 3:** Implement. **Step 4:** Run them, expect PASS.
- [x] **Step 5:** Commit `feat(ios): read a pebble's second emotion`.

The pickers keep one emotion. The server keeps the second through an edit (N7), so iOS sends nothing new.

### Task 9: Path, lists, cards, milestones, opened pebble

**Files:** Modify `PebbleStoneView.swift`, `SpineStone.swift`, `PebbleRow.swift`, `LaidStone.swift`, `TagCard.swift`, `MomentObjectSnapshot.swift`, `VersoStone.swift`, `StoneCell.swift`, `MilestoneMarks.swift`, `SpinePebble.swift`, `PathModel.swift`, the reference suites that show a stone.

**Interfaces:** `PebbleStoneView(inputs: StoneInputs, size: CGSize)` draws `StonePictureView`. `PebbleStoneView.blank(seed:)` is unchanged (D3).

- [x] **Step 1:** Change `PebbleStoneView`, then each caller. Rings, halo, ripple, dip, glint, frames and VoiceOver labels stay as they are.
- [x] While a stone waits, a picture of the same stone at another size stands in, from memory only, before the outline: opening a pebble must not flash one.
- [x] **Step 2:** `PebbleRow` shows its stone at 56 pt instead of 40, as the web does: at 40 a stone gets the simple drawing. Check the row at the largest text size.
- [x] **Step 3:** `PathModel` calls `prepare(for:)` with the loaded weeks' pebbles.
- [x] **Step 4:** Reference suites: a support helper draws the pictures first (`settled(_:within:)`), so renders show stones and not outlines.
- [x] **Step 5:** Run the full suite and SwiftLint. Render the Spine, tag, block and month suites and look at each in both themes, beside the web at the same size.
- [x] **Step 6:** Commit `feat(ios): every pebble wears its new stone`.

### Task 10: The success step

**Files:** Modify `StoneCeremonyStage.swift`, `CompleteRicherStep.swift`, `CompleteFlowView.swift`, `StoneCeremonyDriver.swift`. Test: `StoneCeremonyDriverTests.swift`, `StoneCeremonyTests.swift`.

- [x] **Step 1:** Write the failing tests: `neverCarves` (the timeline is built with `carves: false`), `heroWaitsThenStarts` (the clock starts when the hero's picture is ready, or after 1.5 s at most), `reduceMotionStillLands`.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Hero and landing stones become `StonePictureView`; the live carve leaves the stage; the lift shadow stays. `CompleteFlowView` prepares the material as soon as emotion, polarity and intensity are chosen, so the wait is rare.
- [ ] **Step 4:** Run the tests. On the phone, record a pebble of a material never prepared: no outline, no jump.
  - Simulator, 2026-12-28, filmed: the stone shows about 0.3 s after the step with nothing prepared, under 0.1 s after. No outline, no jump. The phone is still to do.
  - The 1.5 s counts only while the app is active, and starts over on return.
- [x] **Step 5:** Commit `feat(ios): the success step shows the finished stone`. Open the draft PR.

---

## Part 5 · The light

### Task 11: The opened pebble follows the phone

**Files:** Create `Stone/Light/{StoneLean,StoneLight,StoneLightView,TiltSource}.swift`. Modify `StoneEngine.swift`, `StoneCell.swift`. Test: `PebblesTests/Stone/Light/{StoneLeanTests,StoneLightTests}.swift`.

**Produces:**
- `StoneEngine.light(_ job: StoneJob) async throws -> StoneLightSession`: keeps one bake; `draw(lean: SIMD2<Float>) async throws -> CGImage`; `close()`
- `StoneLean.lean(from: CMAttitude, reference: CMAttitude) -> SIMD2<Float>`: −1…1 on each axis, full at 20° from how the phone was held when the page opened; right and up are positive

- [x] **Step 1:** Write the failing tests: zero at the reference, ±1 at 20° and beyond, sign of each axis; `StoneLight` with a fake session: nothing drawn under 0.02 of change, 0.8 of the way left after one 60 Hz frame, never two draws at once, closed when paused, reopened on the next lean, off under Reduce Motion and Low Power Mode.
- [x] **Step 2:** Run them. Expected: FAIL.
- [x] **Step 3:** Implement. `CMMotionManager` device motion at 30 Hz, only while the card is open and at rest, not during its flight nor under a sheet. The kept picture shows until the first lit image, which then takes its place: never both. After 20 s without a lean, free the bake; the next lean opens it again.
- [ ] **Step 4:** On the phone: all nine materials, ten minutes open, memory and heat, 30 images a second. If a material cannot hold it, lower its supersampling from 2 to 1.5 while the light moves.
- [ ] **Step 5:** Ask the maintainer to hold it: 20° and the smoothing are a first guess. Commit `feat(ios): the opened pebble's light follows the phone`. Open the draft PR.

**As built, 2026-12-29:** the numbers are Android's, already approved by hand, not the first guesses above: full at 25°, nothing under 1°, lighter images while it moves and one full image once still. The page's flag is `stoneLightAllowed`.

**On the iPhone 15, scripted lean, 132 pt:** a moving image has one sample a pixel and two thirds of the picture's side. Images a second over three seconds: eight materials 60, night opal 35, and 32 over a minute. At the picture's own side the white opal and the malachite did 33 to 36, and the night opal fell to 21 over two minutes. Thermal state nominal throughout. **Not done:** ten minutes open, and the maintainer's own hand.

---

## Part 6 · What is left

### Task 12: Remove, record, check

- [x] **Step 1:** For each type under `Stone/Lit/` and `StoneCarvingArt`, `StoneShapeParser`, search for callers. Delete only what has none: at least `LitStoneCarve`'s carve view and the ceremony's carving timeline values nobody reads. Keep the painter for the valence picker and the grey outline, and `LitStoneLiftShadow` for the ceremony. Before deleting a test, say what it still protects and move that first.
- [x] **Step 2:** `apps/ios/CLAUDE.md`: one line on where a stone comes from and that its files are generated. Decision log: one entry (iOS draws the shared engine; the 2026-11-26 vector stone stays for the picker and the outline). Parent plan: results and lessons. #1700 (vector stone follow-ups): propose closing what no longer applies.
- [ ] **Step 3:** Move the touched acceptances on the Arkaik map, through its tools only; `development` when Part 1 starts.
- [ ] **Step 4:** Signed-in pass on the iPhone 15: a full year scrolled, light and dark, airplane mode, memory after ten minutes, sign-out then another account, a pebble with two emotions, an edit, Reduce Motion, right-to-left. Photograph ten pebbles beside the web.
- [ ] **Step 5:** Commit, open the draft PR, and ask for the merge of parts 4 to 6 together.

**Step 1, as built, 2026-12-29:** gone: the live carve (`LitStoneCarve`, `paintCarve`), `StoneTones`, the vector glint table and its strengths, the silhouette's frame and centroid, `StonePalette.rgb`. The lift shadow's tests moved to `LitStoneLiftShadowTests`. What the deleted tests protected is either gone too, or held by `LitStonePainterTests` (blank stone, no glyph) and `StoneGlintTests` (strengths). `StoneCarvingArt` and `StoneShapeParser` stay: the picker's stones are carved from them. The 583 reference images drawn again are identical, byte for byte.

**Step 3:** nothing to move: no screen, route or model of the map changes, and no acceptance describes the stones.

**Step 4, in part, iPhone 15, signed in, Release build of part 6, 2026-12-29:**
- The whole history (April to December) scrolled three times in ten minutes by a UI robot: no crash; memory settles at 310 to 340 MB while scrolling, 557 at the highest, 419 at rest.
- The same 200 s walk with the new stones and on a build without them: median 306 and 293 MB, peak 441 and 386, at rest 313 and 323. One run each.
- The night opal's light leaned for ten minutes: 33 images a second, thermal state nominal, 63 MB above the start at most. Again over three seconds each: 60 for eight materials, 39 for the night opal.
- The Path in light and dark, and one opened pebble in both: right.
- **Still to do by hand:** the feel and direction of the light, airplane mode, sign-out then another account, a pebble with two emotions, an edit, Reduce Motion, right-to-left, ten pebbles beside the web.
