# The month's cover (part 2) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** On iPhone, the month's cover becomes a white card: a ring of real stones in raked sand, wrapped in a band of cotton with the three most present people embroidered on it.

**Architecture:** The server ranks the people. Swift works out the card's layout as pure values, and asks the cloth's own script where the stones sit, so the furrows and the stones always agree. The cover is then `PebbleStoneView`s over a `ClothView` of sand, with a second `ClothView` for the band, drawn outside the card's clip.

**Tech Stack:** Postgres (Supabase), Deno harnesses, SwiftUI iOS 17, JavaScriptCore, Swift Testing.

**Spec:** `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`, sections C3 and C5, and the lines of "Proof" about the cover.

**Status:** approved by the maintainer on 2026-12-30, with the sand (Task 2) first. Changed that day from a cream card to a white one.

## The stack

| Part | Tasks | Branch | PR title |
|---|---|---|---|
| 2a | 1 | `feat/<issue>-souls-by-presence` | `feat(db): rank the month's people on its cover` |
| 2b | 2 | `feat/<issue>-sand-on-white` | `feat(core): rake the sand on white paper` |
| 2c | 3–5 | `feat/<issue>-cover-pieces-ios` | `feat(ios): lay the month's cover out in the lab` |
| 2d | 6–8 | `feat/<issue>-cover-ios` | `feat(ios): a month's cover in sand and cotton` |

Issue: a new one, `[Feat] The month's cover in raked sand, with its band`, labels `feat`, `ui`, `ios`, `db`, milestone of #1934. Each merge needs the maintainer's own yes, and so does the push of the migration. Nothing changes for users before 2d.

## Decisions this plan takes

- **D1. Every card of the month is white**, the app's `stock` (night `27 27 30`), the cover and the end card included. On 2026-12-30 the maintainer first chose a cream card, then saw four papers in the simulator with the real sand, stones and band, and chose white throughout.
- **D2. So the sand is tuned again, for white.** It was made for cream, where a furrow has a lit side and a shaded one. Nothing is lighter than white, so by day only the shade is left to carry the relief. The maintainer chose on their iPhone 15 (Task 2): deeper shade by day, today's light by night. The shape of the furrows, their spacing and the stones' places do not move.
- **D3. The band is the card's width plus 6 points.** The spec gives that rule and the figure 369, which was the board's. The app's card is 369 on a 393-point phone, so its band is 375.
- **D4. The script alone places the stones.** `ringOf` turns any rounding difference into points in a crowded month, so it is not rewritten in Swift. A small actor asks `clothRing` without opening Metal, and remembers the answers.
- **D5. The end card shows the cover's own ring scaled down,** not a second picture 110 ms and 2 MB away.
- **D6. The intro waits for its pictures, 0.6 s at most,** the time to find the stones' places included: the sand, the band and every stone, so that nothing comes in half drawn (D9).
- **D7. The sand comes round as a clock's hand,** from the foot and clockwise, as the days lie. *(2026-12-30, the maintainer.)* A stone lands, with its tick, when the sand at its own seat is raked, not on its day's time: a crowded month pushes stones off their day. An empty day no longer ticks, since nothing shows on it. Stones that land within 25 ms share one tick, the firmer. The leaf goes, and its knock moves to the band's arrival.
- **D7 bis. The stones lead, the sand follows.** *(Later the same day, the maintainer on the first version: its fade always cut across the ring, and it began where there was nothing to look at.)* The stones land round the ring at the pace of a whole turn, the first at once. The sand sets out with the first stone, beside it rather than at the foot, and goes round at the stones' own pace: at each place it comes up in 0.35 s from the moment a stone would land there. So it never overtakes one, and it is done 0.4 s after the last of a full month. Its start stays thin until it has come round. Two trials gave the sand a pace of its own: it came too late (0.35 s behind), then ended too late (0.7 s) and drew the eye again. This replaces D7's order and its start; the ticks, the leaf and the band's knock stay.
- **D8. The ring leads, the band is low.** *(2026-12-30, the maintainer on their iPhone 15, over the first cover: "the band is too big, it swallows the ring".)* It is about 81 points high instead of 112, with drawings of 36 and names of 13, and holds up to five people. Names are not cut to fit: larger text or longer names leave fewer people. They stay on the cloth at every text size, up to one and a half times, and show large when held; nothing is written under the band.
- **D9. Nothing stands in for what is not drawn yet.** *(Same day: "rather nothing than a horror while waiting".)* The sand and the band fade in when their pictures are ready, then each stone, drawn from the 1st of the month to the last. A stone whose moment is not loaded is not shown. The flat shape stays only for what cannot be drawn at all. This replaces the tables of Task 4 and the flat stones of Task 5; Task 7's intro has to keep it.
- **D10. By night the sand is at 55 %.** It was the chosen one, but the paper went from `19 19 21` to `27 27 30` under it, so its hollows looked deeper. The maintainer tried 100, 75 and 55 % on their iPhone 15 and chose 55, now in the engine. This replaces D2's "today's light by night".

## Global Constraints

- iOS 17.0, `@Observable`, Swift Testing, `os.Logger`, no `print`. Colours only through `Color.pebbles.<role>`.
- `packages/cloth` changes in Task 2 alone: the sand's paper, light and shade. Never the cotton, the thread, the patches or the ring. `packages/stones` does not change. A picture that looks wrong stops the work.
- Sand 361 square. Band 112 high, glyphs 52 wide centred at 43, names' strip from 73, `ends: true`. Three people at most.
- Names: 16 points, up to 24 with the text size, 120 points wide at most. At the accessibility sizes they are ordinary text below the band.
- Cloth is always laid left to right, and hidden from VoiceOver.
- The band shows no patch in this part. Nothing starts from a glyph or touches it.
- The Home card keeps its small garland, drawn as today. Android and the web do not change.
- Nothing runs at rest.
- Every PR body says `Data safety: no change`.
- Limits on the iPhone 15: C2's, the full sand's 113 ms being accepted; no hitch over 33 ms during the intro. If one is missed, stop and show the figures.

## Review Focus

1. **A wrap kept on the phone before this version**, with no `souls_by_presence`: the band still shows the most present people, never an empty band (Task 1).
2. **A person this phone cannot name yet:** they are skipped and the next one takes their place (Task 4).
3. **Three very long names, or a name in another script or with an emoji:** every name stays on the cloth, and nothing overlaps (Task 4).
4. **A month whose moments have not loaded:** each stone has the right size and family, then gains its sign without moving (Task 5).
5. **The person swipes away, or turns the phone dark, while the cover waits for its cloth:** no blank card on return, and the intro plays once (Task 7).

## Files

| File, under `apps/ios/Pebbles/Features/` | Holds |
|---|---|
| `Cloth/Pictures/ClothRings.swift` (new) | where a month's stones sit |
| `Path/Wrap/Month/Cover/CoverLayout.swift` (new) | the card's measures |
| `Path/Wrap/Month/Cover/CoverBand.swift` (new) | who is on the band, and where |
| `Path/Wrap/Month/Cover/CoverRing.swift` (new) | sand, stones and title |
| `Path/Wrap/Month/Cover/MonthCoverCard.swift` (new) | paper, ring and band together |
| `Path/Wrap/Month/MonthCover.swift` | goes, but for `isShown` and `introBeats`, which move to `MonthCoverCard` |
| `Path/Wrap/Month/Garland.swift` | the Home card's only: loses `reveal`, `inner` and the course's animation |

---

## Part 2a

### Task 1: The people, most present first

**Files:**
- Create: `packages/supabase/supabase/migrations/20270103090000_cover_souls_by_presence.sql`
- Modify: `packages/supabase/scripts/verify-path-wraps.ts`, `verify-home.ts`, and the payloads they dump in `scripts/oracles/`
- Modify: `Path/Wrap/Data/{MonthWrapPayload,MonthWrap}.swift`, `Home/Wraps/HomeWrapsPayload.swift`, the October embedded in `Path/Spine/Debug/SpineFixtureMonth.swift`
- Test: `apps/ios/PebblesTests/Wrap/WrapPayloadDecodingTests.swift`, `Features/Home/HomeWrapsDecodingTests.swift`

**Interfaces:**
- Produces: `cover.souls_by_presence`, an array of soul ids; `MonthCover.soulsByPresence: [String]`, never missing.

- [x] **Step 1: Write the failing checks.** In `verify-path-wraps.ts`, October's `souls_by_presence` is `mara, elio, jules, nadia, bruno, ines`, equal to `persons`' order. The quiet month of two pebbles, which sends no `persons`, still has the key. `verify-home.ts` already compares the two covers whole: extend the cover's type and check its length.
- [x] **Step 2: Write the migration.** It re-emits `path_month_wrap` from `20261023230000` and `path_month_cover` from `20261027090300`, each with one added line after `souls_in_order`:

```sql
'souls_by_presence', (select coalesce(jsonb_agg(soul_id order by n desc, first_at, soul_id), '[]'::jsonb) from souls),
```

  Diff each body against the one it replaces: that line must be the only difference. Keep the grants and comments. No other migration may have re-emitted either function since; grep again on the day.
- [x] **Step 3: Push, with the maintainer's yes.** `npm run db:push --workspace=packages/supabase`, then `db:verify:path-wraps` and `db:verify:home`. Expected: all checks pass, the payloads are dumped again. `db:types:remote` must show no change.
- [x] **Step 4: Write the failing Swift tests.**

```swift
@Test("the cover's people come by presence")
func byPresence()      // October: soulsByPresence == persons.map(\.soulId), and != soulsInOrder
@Test("a wrap kept before the server sent them falls back on the persons, then on the order of appearance")
func keptBefore()      // the key removed: persons' order; persons removed too: soulsInOrder
```

- [x] **Step 5: Decode it.** `CoverPayload.soulsByPresence: [String]?`. The models fall back as the test says; Home's has no `persons`, so it falls back on `soulsInOrder`.
- [x] **Step 6: Run** the iOS suite, the web's Vitest and Android's unit tests, since all three read the dumped payloads. Expected: PASS.
- [x] **Step 7: Commit** `feat(db): rank the month's people on its cover`.

  Applied to the live database on 2026-12-30, with the maintainer's yes. Before that, both functions were compared before and after on 160 made-up months in a throwaway Postgres: only the new key differs. `home-wraps.json` is now recorded with September alone, so it no longer changes with the day it is taken.

## Part 2b

### Task 2: The sand on white

**Files:**
- Modify: `packages/cloth/src/colours.ts` (`paper`), `src/glsl/sand.ts` (its light, never `heightAt`), and what `generate` writes
- Modify: `packages/cloth/src/colours.test.ts`, `scripts/pictures-set.ts`; the sands in the spec's assets
- Test: `packages/cloth/src/colours.test.ts`, `scripts/ios/entry.test.ts`

**Interfaces:**
- Produces: `CLOTH.day.paper` = `255 255 255`, `CLOTH.night.paper` = `27 27 30`: exactly `Color.pebbles.stock`. No name, uniform or signature changes.

- [x] **Step 1: Write the failing test.** The paper is `stock`, by day and by night, read from `PebblesColors.swift` or its asset, so the two can never part. With Increase Contrast, the night's `stock` is a little lighter (`31 31 34`): the same sand is laid on it, and Task 5 looks at it.
- [x] **Step 2: Make white safe.** `up=(lit-paper)/(1.-paper)` divides by zero on white. Hold the divisor above zero, and check in `pictures` that no pixel comes out black, clear by mistake or lighter than its paper.
- [x] **Step 3: Draw three trials**, for the month of 24 and for a light month, by day:
  - **Shade alone, deeper:** today's shade, stronger, with the lit side left as the paper. **Chosen.**
  - **Shade alone, neutral:** the same, without its warm tint, so no cream is left on the white.
  - **A bed of sand:** the ring lies a hair under white (about 250) and fades to pure white before the words and the edges, so its lit sides can be seen again. Refused: on a small screen its veil reads as a shadow.

  By night the card is a little lighter than before: draw today's night light on `27 27 30`, and one deeper trial. **Today's light was chosen.** In every trial the grain stops with the sand, so no square shows on the card.
- [x] **Step 4: Show them to the maintainer** on the iPhone 15, beside today's sand on cream. **Stop here until they choose.** The ring must stay faint, and never look like a record's grooves.
- [x] **Step 5: Keep the chosen one.** Its pictures replace the sands of the spec's assets as the approved ones, with their paper. The other approved pictures are not touched, and the engine must still match them.
- [x] **Step 6: Run** `generate`, `check`, `test`, `jsc` and `pictures`, then the iOS suite. The engine's version changes, so the sands kept on phones are drawn again. Measure the full month's sand on the iPhone 15: 113 ms at most, as today. **Commit** `feat(core): rake the sand on white paper`.

  On the iPhone 15, on 2026-12-30, the worst of a first drawing and twenty more:

  | Sand | Before, two launches | On white | Limit |
  |---|---|---|---|
  | Light month | 48 and 20 ms | 86 ms | |
  | Ordinary month | 56 and 60 ms | 54 ms | |
  | Full month | 107 and 113 ms | 104 ms | 113 ms |

  Memory above rest: 32.5 MB, against 32.7. The light month is the first piece of sand drawn after an install: that first drawing also compiles its shader, and the twenty others take 12 ms (median).

## Part 2c

### Task 3: Where the stones sit

**Files:**
- Create: `Cloth/Pictures/ClothRings.swift`
- Modify: `Cloth/Engine/ClothScript.swift`
- Test: `apps/ios/PebblesTests/Cloth/ClothRingsTests.swift`

**Interfaces:**
- Produces:

```swift
struct ClothSeat: Decodable, Hashable, Sendable { let x, y, width: Double }   // points, in a 361 square
extension ClothScript { func ring(_ pebbles: [ClothSand.Pebble]) throws -> [ClothSeat] }
actor ClothRings {
    static let shared: ClothRings
    func seats(_ pebbles: [ClothSand.Pebble]) async -> [ClothSeat]   // in the order asked
}
```

- [x] **Step 1: Write the failing tests.** The nine months of `packages/cloth/golden/ring.json` give the golden places, to its two decimals. Asked twice at once, the script runs once. An empty month gives no seat. When the script cannot run, each stone still has a seat on its day: the error is logged, and no two days share a place.
- [x] **Step 2: Implement.** The actor opens a `ClothScript` when asked, keeps the last twelve months' answers, and lets the script go after answering. The fallback is each day's own angle, `90° + day × 360/32`, at radius 131. It holds no names, so sign-out needs nothing from it.
- [x] **Step 3: Run the tests.** Expected: PASS. **Commit** `feat(ios): ask the cloth where a month's stones sit`.

**Measured on the iPhone 15** (Release, 2026-12-30, the script opened at each ask, worst of 15): 62 pebbles 58 ms, 38 pebbles in four days 56, 24 pebbles 33, 3 pebbles 14; an answer already known, 0.4 at most. All off the main thread.

### Task 4: The card's measures and the band

**Files:**
- Create: `Path/Wrap/Month/Cover/CoverLayout.swift`, `CoverBand.swift`
- Test: `apps/ios/PebblesTests/Wrap/CoverLayoutTests.swift`, `CoverBandTests.swift`

**Interfaces:**
- Produces:

```swift
struct CoverLayout: Equatable {
    let side: CGFloat        // the sand's square
    let ringTop: CGFloat
    static func fitting(_ card: CGSize, bandHeight: CGFloat?) -> CoverLayout
    static func height(width: CGFloat, bandHeight: CGFloat?) -> CGFloat   // the plain page's card
}
struct CoverBand: Equatable {
    let people: [String]     // soul ids
    let piece: ClothPiece
    let names: [ClothName]
    let height: Double
    static func of(_ cover: MonthCover, lookups: WrapLookups, cardWidth: Double, textScale: Double,
                   namesOnCloth: Bool) -> CoverBand?
}
```

- [x] **Step 1: Write the failing layout tests.**

| Card | Band | Expected |
|---|---|---|
| 369 × 640 | 112 | side 361; band's foot 27 above the card's; the same room above the ring and between ring and band |
| 369 × 500 | 112 | side 361, no room to share |
| 351 × 440 | 112 | side 301: the ring gives way, the band does not |
| 351 × 640 | 112 | side 351: the card's width also limits it |
| 369 × 640 | none | ring centred |

  `height(width:bandHeight:)` is side + band + 27; without a band, side + 54.

- [x] **Step 2: Write the failing band tests.**
  - 0 people: nil. 1, 2, 3 and 9 people: 1, 2, 3 and 3 marks, always centred on the card.
  - Someone `lookups.soulName` does not know is skipped, and the fourth person takes the place.
  - The default glyph is a drawing like any other, sent with the person. When this phone knows a name but not yet its drawing, the name is sewn alone and its mark has `strokes: nil`: never the dashed square of `SoulMark`.
  - The width is the card's + 6; marks and names keep the same centres; `ends` is true.
  - "Mara", "Elio", "Jules": gaps of 38. "Alexandre", "Bartholomé", "Grand-Maman": smaller gaps, never under 14. Three names of 200 points: shortened, none overlaps, the first and last stay 16 inside the card. The same with "👨‍👩‍👧 Ana" and "محمد".
  - `textScale` 1.5: names at 24, strip 39, height 125. `textScale` 3: the same, 24 being the most.
  - `namesOnCloth: false`: no names and no strip, height 86.
- [x] **Step 3: Implement.** A person takes the wider of their name and 66 points. A name may be `min(120 × scale, (card − 32 − 14 × (n − 1)) / n)` wide, given to `ClothLetters.sewn(_:size:widest:)`. The gap is what remains, 38 at most. The strip is `26 × scale` high, and the band grows by as much as it does.
- [x] **Step 4: Run the tests.** Expected: PASS. **Commit** `feat(ios): measure the cover and its band`.

### Task 5: The cover, in the lab

**Files:**
- Create: `Path/Wrap/Month/Cover/CoverRing.swift`, `MonthCoverCard.swift`, `CoverStone.swift`, `Path/Wrap/Debug/CoverBench.swift` and `CoverBenchMonth.swift` (a page of its own in the lab: the phone's bench compiles `Cloth/Debug` without the wrap)
- Modify: `Cloth/ClothView.swift`: its job becomes `ClothJob.init(piece:names:displayScale:colorScheme:)`, for whoever needs to know that a picture is ready
- Modify: `Path/Wrap/Copy/WrapCopy.swift`, `Localizable.xcstrings`: `path.month.withPeople`, "With %@" / "Avec %@"
- Test: `apps/ios/PebblesTests/Wrap/CoverStoneTests.swift`, `WrapCopyMonthTests.swift`

**Interfaces:**
- Consumes: Tasks 1–4.
- Produces:

```swift
struct CoverStone: Identifiable, Equatable {
    let day: Int, index: Int; let inputs: StoneInputs; let centre: CGPoint; let size: CGSize
    static func of(_ cover: MonthCover, seats: [ClothSeat], lookups: WrapLookups, side: CGFloat) -> [CoverStone]
}
struct CoverRing: View { let wrap: MonthWrap; let cover: MonthCover; let lookups: WrapLookups; let side: CGFloat }
struct MonthCoverCard: View { let wrap: MonthWrap; let cover: MonthCover; let lookups: WrapLookups }   // fills the size given
extension WrapCopy {
    static func withPeople(_ names: [String], locale: Locale) -> String
    static func coverSpoken(_ wrap: MonthWrap, locale: Locale) -> String   // "October 2026. Twenty-four pebbles, six people."
}
```

- [x] **Step 1: Write the failing tests.**
  - A stone's longest side is its seat's width × side / 361, its proportions those of `PebbleOutlineGeometry.aspectRatio`. For a side of 361 and a light month the three sizes are 19.14, 27.84 and 40.02.
  - A known moment gives the pebble's own id, sign and families. An unknown one gives the cover's valence, its emotion's family, no sign and the moment's id, at the same place and size. It is shown as a flat shape, with no picture asked: a moment and its pebble have different ids, so the picture would change on loading.
  - `CoverDay.day` counts from 0, the ring's days from 1.
  - An emotion the phone does not know yet gives `StoneInputs.unloadedFamily`, so that grey picture is never kept.
  - Stones come sorted by `centre.y`, the lowest drawn last.
  - `withPeople` and `coverSpoken` in both languages, with one and three people. Names are said in full, never as shortened on the cloth.
- [x] **Step 2: Implement the ring.** The sand asked for at `side`, the stones upright as the board has them, never turned along the ring. In the middle, the month's place, name and year with today's type, scaled by side / 361 and capped at `.large`. No numbers, dots, leaf or glyphs. One VoiceOver header, `coverSpoken`.
- [x] **Step 3: Implement the card.** The deck's own white paper, `MonthDeckPaper`; ring clipped to the card's corner; band over it, unclipped, 3 points out on each side. At the accessibility sizes the names are text under the band. The band is one element for VoiceOver, `withPeople`.
- [x] **Step 4: Add the bench page:** 0, 1, 2, 3 and 9 people; 1, 24 and 60 pebbles; cards of 351 × 440, 369 × 640 and 416 × 740; a switch for the text size. No network.
- [x] **Step 5: Look.** Beside `b-r-couv` of the spec's assets, and `seul-type` as it was before Task 2 (`git show feb94b51a:…/seul-type.webp`, the only one with its stones), for the layout; beside Task 2's chosen sand for the light; with Increase Contrast too; on the reserved simulator, day and night, at three pixels a point. Every stone must sit in its own furrows. Contrast of the names stays above 4.5 to 1 at 24 points, by `ClothContrastTests`' method.
- [x] **Step 6: Run** the iOS suite and SwiftLint. **Commit** `feat(ios): lay the month's cover out in the lab`. Open 2c, and show the bench page to the maintainer on the iPhone 15 before 2d.

## Part 2d

### Task 6: The cover in the wrap

**Files:**
- Modify: `Path/Wrap/Month/{MonthDeck,MonthDeckCard,MonthPage,MonthCover,Garland}.swift`, `Home/Wraps/HomeWrapCard.swift`, `WrapCopy.swift`, `Localizable.xcstrings`
- Test: `apps/ios/PebblesTests/Wrap/MonthDeckTests.swift`, `WrapCopyMonthTests.swift`; `References/{WrapMonthReferences,WrapIntroReferences}.swift`

**Interfaces:**
- Consumes: `MonthCoverCard`, `CoverRing`, `CoverLayout.height`.

- [x] **Step 1: The deck.** `MonthDeck.card` gives `.cover` a `MonthCoverCard` with `MonthDeckMotion.inset`, in place of `MonthDeckCard`: no margin, month or stepper, and the same scroll transition, so the band lifts and turns with its card. The other cards keep their margin, and their stepper still counts the cover.
- [x] **Step 2: The end card.** Paper and margin as today. It shows the cover's `CoverRing` at the cover's own side, scaled to its room, settled, without a band.
- [x] **Step 3: The plain page.** `MonthPageSections` shows the cover as a card of `CoverLayout.height`, inset 12, with its paper and shadow.
- [x] **Step 4: Remove what no longer shows:** the summary, "the persons, in order of appearance", the colophon, the glyphs in the ring, `MonthCoverGarland`, their strings and tests, and `inks` and `papers` from the Swift model if nothing reads them. The payload keeps them for Android and installed builds. Garland becomes the Home card's alone: render the Home card before and after, the two pictures must be identical.
- [x] **Step 5: Tests.** `MonthDeck.cards` is unchanged; the cover's step is still 0 of 9. The references await `ClothPictures.picture(_:)` and `ClothRings.seats(_:)` first, since `ImageRenderer` runs no task.
- [x] **Step 6: Run** the iOS suite. **Commit** `feat(ios): a month's cover in sand and cotton`.

### Task 7: The intro

**Files:**
- Modify: `Path/Wrap/Intro/{IntroBeat,IntroScore,IntroViews}.swift`, `Cover/{CoverRing,MonthCoverCard}.swift`
- Test: `apps/ios/PebblesTests/Wrap/{IntroScoreCoverTests,IntroHapticsTests,IntroClockTests}.swift`

**Interfaces:**
- Produces: `IntroKey.sand` and `.band`, in place of `.course`, `.leaf`, `.numeral`, `.soul`, `.summary`, `.names`, `.colophon`, `.slot` and `.seal`; `IntroScore.cover(stones: [IntroCoverStone], band: Bool)`; `CoverSweep`; `introSequence(_:ready: Bool = true, beats:)`, which registers the sequence only once ready.

- [x] **Step 1: Write the failing score tests.**
  - `.sand` starts at `sandAt` and lasts `sandSpan`.
  - Each stone has its `.stone(rank)` when the hand has raked its seat (D7); an empty day has no beat and no tick.
  - `.band` comes last, at `sandAt + sandSpan + bandAfter`, whole, with the `.knot` tick. Without people there is no `.band` beat, and the score ends with the later of the sand and the last stone.
- [x] **Step 2: Write the failing clock tests.** On top but not ready: `.waiting`, and nothing plays. Ready: it starts. Left while waiting, then back: it plays once. Skipped by a tap while waiting: settled. Replayed: ready at once.
- [x] **Step 3: Implement.** The sand comes round under a mask. Stones pop at their `.stone`. The band rises. The cover is ready once its seats are known and memory has its sand and its band, or 0.55 s after the seats, 0.6 s in all. A change of light while waiting asks again and does not start the count again.
- [x] **Step 4: Run** the iOS suite, then watch the intro in the Spine lab, with one pebble, 24 and 60; then the plain page under Reduce Motion and under VoiceOver. **Commit** `feat(ios): the sand comes with its stones, then the band`.

### Task 8: On the phone, and closing

**Files:**
- Modify: `Cloth/Pictures/ClothPictureStore.swift` (its limit); this plan; the spec's "What exists today"

- [x] **Step 1: The store.** Twelve covers take about 28 MB in one light and 55 in both. Raise the limit from 40 to 64 MB; it lies in Caches, which iOS may empty. Test: 24 covers' worth of files stay, and the 65th megabyte removes the oldest used.
- [x] **Step 2: Measure on the iPhone 15**, first after an install, then on a second launch:

| Figure | Limit |
|---|---|
| From the card on top to the intro's first frame | 0.6 s, 0.1 s when kept |
| Stones still flat when they land, month of 24 | none on a second launch; shown to the maintainer for a first |
| Longest hitch in the intro, 24 and 60 pebbles | 33 ms |
| Memory above rest, cloth and stones drawing together | 40 MB for the cloth's part; the whole is written down |
| A drawing that waits for a save | written down |
| Added to the app | 0.1 MB |

- [ ] **Step 3: By hand, with the maintainer:** the faint ring outdoors; swiping between months, and throwing the cover away and back; dark mode while it is open; the largest text; the smallest supported phone, in the simulator; VoiceOver on the plain page; sign out, sign in, then a month: nobody else's names.
- [x] **Step 4: Close.** Write the figures here with the lessons learned. Update the Arkaik map's month view with `update_node`. Add one entry to `docs/decisions/log.md` for the cover's white paper, the sand made for it, and the band's rule. **Commit** `docs(ios): what the cover's build taught us`.

### What the iPhone 15 said, 2026-12-30

Debug build, sand, band and stones, three runs of `--cover-measure`; the last line is with the wait counted from the start.

| | Before the first frame | Longest frame | Late frames | Memory above rest |
|---|---|---|---|---|
| 24, never drawn | 421 to 561 ms | 17 ms | 0 | 6 MB at most |
| 24, kept | 45 to 49 ms | 29 ms | 1 at most, of 220 | 0 |
| 60, never drawn | 630 to 637 ms, then **583** | 30 ms | 1 at most | 5 MB |
| 60, kept | 64 ms | 19 ms | 0 | 0 |

No stone is flat when it lands: with 60 never drawn, the last is drawn 0.51 s after the first frame, and the first lands at 0.58 s. Frames are counted on the main thread, and memory is the app's own: what the screen's server does is not seen. The app gains code only, no resource; its weight was not measured apart. How long a drawing waits for a save was not measured.

With the stones leading (D7 bis), measured the same way that evening: one late frame of 207 in one case of four, 27 ms, and none elsewhere; waits of 649, 48, 579 and 64 ms.

### Lessons learned

- **Home holds no moments.** The month opened from Home would have had raked sand and no stone: the old garland drew from the cover alone, the new stones need each pebble's drawing. Fixtures knew every moment, so no test said it. `HomeWrapSheet` now reads the month's part of the Path.
- **A wait must not count while nobody looks.** The pager lays the next month out during the swipe: a slow finger used the whole wait up.
- **A mask must follow the seats, not the days.** A crowded month pushes stones off their day, and a hand that follows the days lands them on unraked paper.

## Not in this part

Patches on the band, a band on a pebble, tapping a person, the Home card, Android and the web. The measure on the iPhone XR waits for that phone to be registered.
