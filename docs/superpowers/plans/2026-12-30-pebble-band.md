# The band on a pebble (part 3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On iPhone, an opened pebble shows its people embroidered on a band of cotton that passes behind the foot of its object, and scrolls when they do not all fit.

**Architecture:** Swift works out the band as a pure value, from the people the object already names. The view is one `ClothView`, in a horizontal scroll when it is wider than the screen. It is the first of the page's blocks, so it fades, hides and prints with them, and nothing of the flight changes.

**Tech Stack:** SwiftUI iOS 17, the cloth engine of part 1, TypeScript (Vitest) for the row's rules, Swift Testing.

**Spec:** `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`, sections C4 and C5, and the lines of "Proof" about the band.

**Status, 2026-12-31:** Part 3a (Tasks 1 to 3) is merged (#1969). The maintainer refused its look on the phone, and `2026-12-31-three-stitches.md` replaced it: they approved the new one. Part 3b (Tasks 4 and 5) is next, as Part C of that plan. **Where the two differ, that plan wins:**

| Here | Now |
|---|---|
| Band 146 high, 34 behind the object's foot | 150 high, 24 behind (`PebbleBand.overlap`) |
| Drawings 54 wide, centred at 76 | 48 wide, centred at 84 |
| Names' strip from 108, baseline at 126, 16 points | From 114, baseline at 132, 17 points, sewn in thread |
| `PebbleBand.Size`, approved and smaller (D8) | Gone |
| D6, about 29 people on 2,800 points | About 26 with ordinary names, then "+N" |

## The stack

| Part | Tasks | Branch | PR title |
|---|---|---|---|
| 3a | 1–3 | `feat/1966-pebble-band-lab-ios` | `feat(ios): lay a pebble's band out in the lab` |
| 3b | 4–5 | `feat/1966-pebble-band-ios` | `feat(ios): the people of a pebble, embroidered under it` |

Issue: #1966, `[Feat] The band of people on an opened pebble`, labels `feat`, `ui`, `ios`, milestone M64 · New Path. The PRs also carry `core` when they touch the package. Each merge needs the maintainer's own yes. Users see nothing before 3b.

## Decisions this plan takes

- **D1. The row's rules stay the package's, and Swift copies them.** The page needs the places on its first frame, and opening the script takes several milliseconds off the main thread. `rowOf` is short arithmetic, so it is ported, and held to answers the package writes. The rule of the stops, now in the lab only, joins it there for Android.
- **D2. The band is the first of the page's blocks.** It then fades with them, is not read while they are hidden, and arrives with them when a moment becomes a pebble.
- **D3. Nothing stands in for a band not drawn yet.** The maintainer's rule from the cover. The band's height is held from the first frame, so the page never moves, and the picture fades in. The flat shape shows only for a band that cannot be drawn at all.
- **D4. When the people change, the former band stays until the new one is drawn.** The rest of the people, or their drawings, may arrive after the opening: the band must not blink.
- **D5. Names stay on the cloth at every text size**, up to 24 points, and show large when held, as on the cover. This replaces the spec's text under the band at the accessibility sizes.
- **D6. The cloth is 2,800 points long at most, about 29 people.** That is the longest one measured in memory, 16.5 MB. Past it the last place reads "+4", with no drawing. VoiceOver still says everyone.
- **D7. The page's closing swipe wins at the edge.** A drag from the first 20 points of the screen closes the pebble, as today, and does not move the cloth.
- **D8. The size is the approved one, 146 high with drawings of 54.** The cover's band was approved on a board too, then found too big on the phone. So the lab also has a smaller trial, and the maintainer chooses on the iPhone 15 before the page changes.

## Global Constraints

- iOS 17.0, `@Observable`, Swift Testing, `os.Logger`, no `print`. Colours only through `Color.pebbles.<role>`.
- Band 146 high, its first 34 behind the object's foot. Drawings 54 wide, centred 76 from the top. Names' strip from 108, baseline at 126, names 16 points.
- A person takes the wider of their name and 68 points. 26 between two people, 26 at each end.
- Names are 120 points wide at most at the usual text size, and grow with it up to 1.5 times; the band grows with them.
- The band is as wide as the screen at least, `ends: false`, laid left to right in every language.
- However hard it is scrolled, no end of the cloth comes inside the screen. It rests with a person whole at the start, or on one of its ends.
- Nothing starts from a glyph or touches it. No patch in this part. A tap on a person does nothing.
- No people, no band. A moment without a pebble has no band: it comes with #1914.
- The object, its printed names, the Path, the cover, Android and the web do not change.
- The cotton, the thread and the shaders do not change. A picture that looks wrong stops the work.
- Nothing runs at rest.
- Every PR body says `Data safety: no change`.
- Limits on the iPhone 15: C2's, and no frame over 33 ms during the opening. If one is missed, stop and show the figures.

## Review Focus

1. **A drawing or a person known only after the opening:** the band changes once, without a blink, and the note below does not move (Tasks 3 and 4).
2. **A drag from the screen's edge that starts on the cloth:** the pebble closes and the cloth stays still (Task 4).
3. **Everyone removed in the edit sheet, or a first person added:** the band goes or comes, with no empty strip left (Task 4).
4. **Two people with the same name, a name of emoji alone, a blank name:** nobody is merged, no empty place, and the band shows the people the object names (Task 2).
5. **A pebble opened without its data** (from a person's page, or after a relaunch): no band over the blank card, then the band with the blocks (Task 4).

## Files

| File | Holds |
|---|---|
| `packages/cloth/src/row.ts`, `golden/row.json` (new, generated) | the row, its stops, and answers for the apps |
| `Features/Cloth/ClothRow.swift` (new) | the row, in Swift |
| `Features/Cloth/ClothBandScroll.swift` (from `Cloth/Debug/`) | the scroll, its ends and stops |
| `Features/Path/Card/Band/PebbleBand.swift` (new) | who is on the band, and where |
| `Features/Path/Card/Band/PebbleBandView.swift` (new) | the band on the page |
| `Features/Path/Card/Debug/PebbleBandBench.swift` (new) | the lab's page |

Swift paths are under `apps/ios/Pebbles/`.

---

## Part 3a

### Task 1: The row, and where it stops

**Files:**
- Modify: `packages/cloth/src/row.ts`, `scripts/outputs.ts`; what `generate` writes
- Create: `Features/Cloth/ClothRow.swift`; move `ClothBandScroll.swift` out of `Debug/`
- Modify: `Features/Cloth/Debug/ClothBenchView.swift`: the "settles" switch goes
- Test: `packages/cloth/src/row.test.ts`, `scripts/outputs.test.ts`, `apps/ios/PebblesTests/Cloth/{ClothRowTests,ClothBandScrollTests}.swift`

**Interfaces:**
- Produces:

```ts
export function stopsOf(row: { seen: readonly (readonly [number, number])[]; width: number; viewport: number }): number[]
```

```swift
struct ClothRow: Equatable {
    let width: Double, centres: [Double], scrolls: Bool
    static func of(widths: [Double], side: Double, gap: Double, end: Double, viewport: Double) -> ClothRow
}
struct ClothBandScroll<Cloth: View>: View { let people: [ClosedRange<Double>]; @ViewBuilder let cloth: Cloth }
```

- [x] **Step 1: Write the failing package tests.** `stopsOf` gives what `ClothBandStops.stops` gives today: six people of 90, 26 apart, on 393 points, stop at `0, 116, 232, 329`. A cloth no wider than the screen has the one stop 0. `golden/row.json` is among `outputs`, so CI fails when it is stale.
- [x] **Step 2: Implement.** The golden file holds, for 0, 1, 2, 3, 4, 6, 12 and 29 people, short, mixed and 120-point names, on screens of 320, 375, 393, 402, 430 and 440: what is asked, `rowOf`'s answer and `stopsOf`'s.
- [x] **Step 3: Run** `npm run generate`, `check`, `test` and `jsc` with `--workspace=@pbbls/cloth`. Expected: PASS. The engine's version changes, so phones draw their kept pictures again, once. `git diff --stat` must show no shader changed.
- [x] **Step 4: Write the failing Swift test**, `matchesThePackage`: every case of `row.json` gives the same width, centres, scrolls and stops, to 0.001.
- [x] **Step 5: Port `rowOf`, move the scroll, drop `settles`.** The band always settles on a person.
- [x] **Step 6: Run** the cloth suites. Expected: PASS. **Commit** `feat(ios): place a band's people as the cloth's own rules do`.

### Task 2: Who is on the band, and where

**Files:**
- Create: `Features/Path/Card/Band/PebbleBand.swift`
- Test: `apps/ios/PebblesTests/Card/PebbleBandTests.swift`

**Interfaces:**
- Consumes: `ClothRow.of`, `ClothLetters.sewn` and `.width`, `ObjectPeople.line`.
- Produces:

```swift
struct PebbleBand: Equatable {
    struct Person: Equatable { let id: String; let name: String; let strokes: [GlyphStroke]? }
    struct Size: Equatable { let height, side, centre, strip: Double; static let approved: Size; static let smaller: Size }
    let piece: ClothPiece
    let names: [ClothName]
    /// Each person's name or drawing, the wider, from the band's left: where the scroll stops.
    let seen: [ClosedRange<Double>]
    let height: Double
    let scrolls: Bool
    static let overlap = 34.0
    static func people(_ detail: MomentDetail, glyphs: [String: [GlyphStroke]], order: [String]) -> [Person]
    static func of(_ people: [Person], width: Double, textScale: Double, size: Size = .approved) -> PebbleBand?
}
```

- [x] **Step 1: Write the failing tests about people.**
  - The order is the object's: `people(...)` gives the ids of `ObjectPeople.line(for:soulNames:order:locale:namedInFull:)` with nobody folded, for the Path's order and for `[]`.
  - A blank name is skipped, as on the object. Two people called "Léa" are two people. A repeated id counts once.
  - A person whose drawing this phone does not have yet has `strokes: nil`: their name is sewn under bare cloth, and nothing stands for the drawing.
  - Someone with a name of emoji alone is there with their drawing, and is left out without one.
  - A moment without a pebble gives nobody.
- [x] **Step 2: Write the failing tests about places.**
  - Nobody, or a width of 0: nil.
  - 1, 2 and 3 people on 393 points: centred, width 393, `scrolls` false. 12 people: wider than the screen, the first person's place starting at 26, `scrolls` true.
  - `ends` is false, marks are 54 wide centred at 76, the strip starts at 108, the height is 146.
  - "Bartholomé-Maximilien de la Tour" is cut at 120 points with an ellipsis.
  - `textScale` 1.5: names of 24, strip 39 high, height 159, names cut at 180. `textScale` 3: the same. `textScale` 0.8: as 1.
  - 60 people: at most 2,800 points wide, the last name is "+" and the number left out, and its mark has no strokes.
  - `seen` is centred on each mark, as wide as the wider of the name and the drawing.
- [x] **Step 3: Implement.** `Size.smaller` is 118 high, drawings of 44 centred at 64, strip from 86. Its overlap is 34 too. It exists for the lab alone and goes with Task 4.
- [x] **Step 4: Run the tests.** Expected: PASS. **Commit** `feat(ios): measure a pebble's band`.

### Task 3: The band, in the lab

**Files:**
- Create: `Features/Path/Card/Band/PebbleBandView.swift`, `Features/Path/Card/Debug/PebbleBandBench.swift`
- Modify: the developer page of Settings, beside the cover's bench; `PebblesApp`'s launch arguments, as for `--cover`
- Test: `apps/ios/PebblesTests/Card/{PebbleBandViewTests,PebbleBandFootTests}.swift`

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces: `struct PebbleBandView: View { let people: [PebbleBand.Person]; var size: PebbleBand.Size = .approved }`. It takes the width it is given and its own height, and shows nothing without people.

- [x] **Step 1: Write the failing view tests**, with a stand-in for the engine:
  - `heldFromTheFirstFrame`: the view has its height before any picture is there, and nothing is drawn in it.
  - `noBlink`: a band is shown, then a person gets their drawing. Until the new picture is ready the former one stays, then the new one takes its place, in one frame.
  - `oneAskOnly`: on a 402-point screen, only a band 402 wide is asked for, never one of the 393 points a page assumes at first.
  - `leavesWithItsPeople`: from two people to nobody, the view is gone at once.
- [x] **Step 2: Implement.** The height does not depend on the width, so it is held by a frame; the width is read inside it. `@ScaledMetric` gives the text scale. `ClothView` is asked with `awaited: .nothing`. The scroll is cut at the screen's sides but not above or below, where the shadow falls, so that no cloth shows beside a page that slides away.
- [x] **Step 3: VoiceOver and held text.** The band is one element, `WrapCopy.withPeople` with every name in full, "With Mara, Alexandre and Grand-Maman". Held, the same words show large (`accessibilityShowsLargeContentViewer`).
- [x] **Step 4: Write the foot's test.** For each of the six objects, with and without a photo, drawn opened at 361 points: along the line where the band's top passes, 34 above the foot, and down to the foot's own edge, the middle half of the object is opaque. An object that lets the band's top hem show is a stop: show it to the maintainer before giving it a figure of its own.
- [x] **Step 5: Add the bench page.** Each object over its band; 0, 1, 2, 3, 4, 6, 12 and 60 people; the approved size and the smaller; text usual, larger and accessibility; day and night; right to left; the nine difficult drawings as people. A button plays the opening with the real `FlightEffect` and the page's own times. No network.
- [x] **Step 6: Look.** Beside `b-r-six-droit` and `-nuit` of the spec's assets, on the reserved simulator, day and night, at three pixels a point. Then film hard flings past both ends: cloth at both edges in every frame, by night too, which the lab's first trial had not checked.
- [x] **Step 7: Run** the iOS suite and SwiftLint. **Commit** `feat(ios): lay a pebble's band out in the lab`. Open 3a.
- [x] **Step 8: Show the bench to the maintainer on the iPhone 15. Stop here until they choose the size**, and until the band's top looks right behind each object.

## Part 3b

### Task 4: The band on the page

**Files:**
- Modify: `Features/Path/Card/{HeldCardPage,HeldCardPageBlocks,MarkPrint}.swift`; `PebbleBand.swift`, which loses the size not chosen
- Test: `apps/ios/PebblesTests/Card/PebbleBandPageTests.swift`; `HeldCardStill.swift` and `References/{HeldCardPageReferences,HeldCardBareReferences}.swift`

**Interfaces:**
- Consumes: `PebbleBandView`, `PebbleBand.people`, `PebbleBand.overlap`.
- Produces: `HeldCardPageBlocks` gains `people: [PebbleBand.Person]`.

- [ ] **Step 1: Write the failing tests.**
  - `underTheObject`: the band's top is 34 above the object's foot, its sides are the screen's, and the note starts `CardLayout.blocksGap` below it.
  - `noPeopleNoBand`: the page without people measures what it does today, to the point.
  - `stillWhileLoading`: from the Path's data to the loaded moment with the same people, the band's frame does not move and no new picture is asked for.
  - `printLandsAtRest`: the last frame of `MarkPrint` has the band where the page at rest has it.
  - `closingDragLeavesTheCloth`: in the leading 20 points, in both layout directions, a touch does not reach the scroll.
- [ ] **Step 2: Put the band first in `HeldCardPageBlocks`,** outside the column of the card's width, and raised by the overlap and the gap. It takes the blocks' opacity, touches and VoiceOver as they are.
- [ ] **Step 3: Keep the object above.** The card in `HeldCardPage.page`, and the object's slot in `MarkPrint`, are raised over the blocks, so the foot, its shadow and a card in flight all pass over the cloth. The card's `Flying`, `FlightRaster` and measured rest do not change.
- [ ] **Step 4: Guard the edge.** A clear strip 20 points wide lies over the band's leading side, by the page's direction and not the cloth's. It takes the touch before the band's scroll; the page's own swipe and its vertical scroll still get it.
- [ ] **Step 5: Give it its people** from `shownDetail`, the page's `soulGlyphs` and `request.soulOrder`, the object's own.
- [ ] **Step 6: Update the references.** `HeldCardStill` lays the band's cloth without its scroll, and awaits its picture first, since `ImageRenderer` runs no task. Add a page with three people and one with twelve.
- [ ] **Step 7: Run** the iOS suite, then check on the simulator with fixtures: a pebble opened from the Path, from a person's page, closed by the button, by the swipe from the edge over the cloth and in the middle of a scroll; its people edited to nobody and back; a moment made into a pebble; Reduce Motion; right to left; the smallest supported phone; VoiceOver's order: the object, the people, the note. **Commit** `feat(ios): the people of a pebble, embroidered under it`.

### Task 5: On the phone, and closing

**Files:** Modify this plan; the spec's header, C4, C5 and "What exists today"; `docs/decisions/log.md`

- [ ] **Step 1: Measure on the iPhone 15**, by the bench's opening, with `CoverMeter`: pictures never drawn, then kept; 3, 6 and 12 people.

| Figure | Limit |
|---|---|
| From the press to the band's picture, never drawn | written down; the blocks start to show at 0.18 s |
| The same, kept | on the first frame where the blocks show |
| Longest frame while it opens | 33 ms |
| Longest frame while the band scrolls | 17 ms, one screen refresh |
| Memory above rest, drawing twelve people | 40 MB |
| Weight of a kept band | written down; the store holds 64 MB, covers included |

- [ ] **Step 2: By hand, with the maintainer, signed in:** a pebble with one person, with three, and with many; the closing swipe over the cloth; the band under each kind of object; the largest text; VoiceOver; sign out, sign in, then a pebble: nobody else's names.
- [ ] **Step 3: Close.** Write the figures here with the lessons learned. Update the Arkaik map's pebble view with `update_node`, and Android's note that part 3 is done. Add one entry to `docs/decisions/log.md`: what the band shows, that nothing stands in for it, and who wins at the edge. **Commit** `docs(ios): what the pebble's band taught us`.

## What the spec says and this plan changes

| The spec | Here |
|---|---|
| At the accessibility sizes, names are text below the cloth (C5) | They stay on it (D5), the maintainer's rule for the cover |
| Flat cloth while a picture is not ready (C2) | Nothing, then the picture (D3), the same |
| No limit to the people | 2,800 points of cloth (D6) |

## Not in this part

Patches on the band (part 6), the band of a moment without a pebble (#1914), a tap on a person, and Android, whose plan follows this part.
