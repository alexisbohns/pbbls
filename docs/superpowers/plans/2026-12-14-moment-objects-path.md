# The Path without the rail, and the layout setting (part 2 stack 4, part 3) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A week on the Path can be read without the rail: a week calendar of seven stones under the week's line, then each day as a label line followed by its objects, straight and centred in the full column; a per-device setting `path.layout` keeps today's rail available, and the rail-less layout becomes the default in the last part.

**Architecture:** One layout value, `PathLayout`, rides on `SpineFeedContext` and is read by the one row builder (`SpineWeekRows`) and the one row view (`SpineRowView`); the rows are the same cases in both layouts, with one added case (`.calendar`) that only the open layout emits. The slot (the button, the resolved object or entry, frame reporting, hide-while-open, VoiceOver, context menu, press claim) is moved out of `SpinePebble` into `SpineSlot` first, so the rail row and the new open row share it and neither duplicates the feed. The week calendar is a pure function from a page to seven cells, drawn by its own view.

**Tech Stack:** SwiftUI (iOS 17), `@Observable`, Swift Testing, reference images (`ReferenceImage`), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md`, sections "The Path without the rail" (Part 2) and "Part 3 — the layout setting". Board: `apps/ios/build/card-exploration/j/` (git-ignored; j1 today's rail, j2 on the table, j3 the week's band of seven stones). The maintainer's calls on that board: no rail, objects straight (no tilt), aligned and centred in the full column, the week calendar above, **no passe-partout frames** (j3's frames are out of scope).

**Prerequisites:** part 2 stacks 1 to 3 are merged (`docs/superpowers/plans/2026-12-14-moment-objects-foundations.md` and its successors). From them this plan assumes: `SpineCard` draws `MomentObjects.resolve(slug, for: MomentObjectSnapshot)`; a photo-less pebble may resolve to an object (`tag`, `telegram`, `cassette`); a photo-less `classic` pebble and a moment with no pebble keep `SpineEntry`. Where `SpinePebble.slot` chooses between an object and `SpineEntry` after stack 3 is the code Task 1 moves.

## Status on 2026-12-17 (read first, overrides what follows)

- **The maintainer's calls are taken** (2026-12-17), all as recommended: the week calendar sits beside the Contents tile, not instead of it; an empty week draws no calendar; the rail-less layout becomes the default in part D, the rail stays in the setting; Decision 2's measures (column 330, 28, 40) are the start, tuned on the device. Decisions 2, 5, 6 and 11 are unblocked.
- **New rule (amended spec, decision log 2026-12-17):** after stack 3 every moment resolves to an object: a nil skin draws its proposal, and a moment with no pebble draws its proposal without the pebble's mark. `SpineEntry` remains only for a stored `classic` with no photo. Read the prerequisites below with that in mind; the open feed must still lay out `SpineEntry` for that case.
- **Weight:** a dense week is now all objects. Measure `SpineFixtureWeek.dense` with every moment an object (memory and scroll) on the device before part D makes the layout the default.
- **Decided 2026-12-18: a bare moment's object flies to its page.** The bare page shows the unsealed object at the top (no turn, no verso), the page blocks follow as for a pebble, and a completion's print becomes the pebble's mark landing on the object in the model chosen on "Sa carte". Spec, "How a bare moment opens". This is new work with no task yet: plan it as its own part (after C, before D) before building it; it does not gate parts A–C.
- **The iOS reference gate is retired** (#1781): ignore every `rebaseline-ios-screenshots` step; references render on demand only.

## Status on 2026-12-16

- Stacks 1 and 2 are merged (main `4061bb59f`); stack 3 (choosing) is not built. This stack runs after stack 3: both touch `PathView` and `HeldCardPage`, and Task 1 moves `SpinePebble.slot` as stack 3 leaves it (today it is at `SpinePebble.swift:167`, choosing `SpineCard` or `SpineEntry` through `MomentObjects.drawsObject`).
- **#1743 is closed.** File a new issue (`[Feat] iOS: the Path without the rail, and its layout setting`, labels `feat`, `ios`, `ui`, milestone "M64 · New Path") and use its number in the four branch names and PR bodies instead of 1743.
- The decision log already holds the skin entry (2026-12-16); this stack appends its own, it does not edit that one.
- Weight and battery (maintainer, binding): the calendar's seven stones are drawn once per page and memoised; no timer, no animation at rest; the open feed must scroll `SpineFixtureWeek.dense` no worse than the rail (measure, do not assume).
- The simulator `iPhone 17 path` does not exist. Create it, or use `iPhone 17 cards` with `-derivedDataPath build/dd-cards`.
- CI compiles with Xcode 26.3 (see the choosing plan's note on typed angles and long expressions).
- Open calls for the maintainer are in `docs/superpowers/plans/2026-12-16-moment-objects-handover.md`; Decisions 2, 5, 6 and 11 wait on them.

## Parts of this stack (bottom to top)

| Part | Branch | PR title | Default layout after merge |
|---|---|---|---|
| A | `feat/1743-ios-path-layout-seam` | `feat(ios): a layout value for the path, the slot on its own` | rail (no pixel moves) |
| B | `feat/1743-ios-path-week-calendar` | `feat(ios): the week calendar for the path without the rail` | rail |
| C | `feat/1743-ios-path-open-feed` | `feat(ios): the path without the rail` | rail (open reachable from the Spine lab only) |
| D | `feat/1743-ios-path-layout-setting` | `feat(ios): choose the path's layout in settings` | **open** |

#1743 is part 2's iOS issue; if the maintainer opens a separate issue for part 3, part D takes its number (`feat/<n>-ios-path-layout-setting`). All four carry `-ios` so Vercel skips them. Milestone "M64 · New Path" unless the maintainer says otherwise.

## Decisions

1. **Coexistence.** `enum PathLayout: String, CaseIterable, Identifiable { case rail, open }`, `static let storageKey = "path.layout"`, in `Features/Path/Spine/PathLayout.swift`. It is a field of `SpineFeedContext` (`var layout: PathLayout = .rail`), so every existing caller, the fixture and every reference stay on the rail without an edit. Readers, and only these: `SpineWeekRows.verso` / `.days` (which rows, which pads), `SpineRowView` (`.seam` → `DaySeam` or `DayLine`; `.pebble` → `SpinePebble` or `SpineObjectRow`), `SpineWeekView` and `SpineWeekStack` (ground and top pad), `WeekMouth` (its rail stub), `SpineWeekView.perform` (the go target), `SpineLayout.column(width:layout:)`, `PathView` (reads the stored value, part D), `SettingsSheet` (writes it, part D), `SpineLabView` (Debug picker, part C). No second row builder.
2. **Open geometry** (`SpineLayout.Open`, points, never scaled): `margin = 20` (the tiles' `versoPadX`), `maxColumn = 330`, `column(width) = min(width − 2 × margin, maxColumn)` (330 at 393; today's rail column is 293). An object is centred in the page: its x is `(width − objectWidth) / 2`. Object sizes keep stack 2's sizing fed with this column, and `CardSizes`' intensity caps stay as they are (330 / 370 / 400 tall for intensity 1 / 2 / 3): intensity still reads as size, and a tall portrait object never exceeds its cap. `SpineEntry` sits leading at the margin, its 22 ch measure unchanged (text centred under centred objects reads as a caption). Vertical rhythm: `feedTop = 12` under the calendar or tiles; `dayTop = 40` from a day's last object to the next label line; `labelGap = 14` from the label line to the first object; `objectGap = 28` between objects of a day; `dayBottom = 34` under the last day (today's `dayPadBottom`).
3. **Still days and the ground.** A still day is its label line with the still word after it on the same baseline ("mar. 8 · calme"), then `dayTop`. The raked ground goes in the open layout: its mask is built around the rail's margin and it has nothing to rake without it; the page is plain `surface`. The rail layout keeps both unchanged.
4. **Press target.** The rail's only arrival animation on the Path is the contents → press flow (`StonePressRequests`, a row of the week sheet's contents list). The stone ceremony's second act lands in the success step's own week row (`StoneCeremonyCellKey`), never on the Path: nothing to retarget there. In the open layout `perform` scrolls the moment's row to the centre and requests the press as today; `SpineObjectRow` claims it and plays a nudge on the object (scale 1 → 0.97 → 1 over `StoneMotion.total(still: false)`; none under Reduce Motion). It never opens, as today (D8).
5. **The week calendar and the Contents tile.** The calendar sits beside the tile, not in its place: the calendar is the first row under the week's line (line, calendar, tiles, days), and the tiles row is unchanged. Why: the tiles are the server's list (`wrap.tiles`, shared with Android) and each opens a tab of the week sheet, so dropping `.contents` client-side would also drop the sheet's contents list, the only place a week's moments are named and timed; the calendar is navigation and shows before the wrap loads. The overlap (both show the days' stones) is judged on the device; the fallback is a client-side filter of `.contents` under `.open`, one line in `SpineRowView`, not part of this plan.
6. **Calendar data.** `WeekCalendar.cells` gives seven cells, Monday first in the page's calendar. A day's top stone is its most intense pebble (highest `intensity`; ties keep reading order, the earliest); a bare moment never beats a pebble, and a day of bare moments shows its first, blank. `count` is all the day's moments (what a tap scrolls to); the badge shows from 2, capped at "9+". Days after today that `SpineWeekBuilder` skips are `.future`: drawn as the dotted outline at 40 % and not buttons. An empty week (no contents) draws no calendar, as it draws no tiles or mouth.
7. **Markers.** The rail draws no today mark (`SpineDay.isToday` has no reader), so the calendar adds none. The reading day (`model.readingDay`, D12) gets the contents list's mark: a 5 pt `onSurface` dot (`readingDot`) under that cell's number. `DayMark` keeps reporting from day lines and object rows, so the sheet lists and persons keep following.
8. **Tap to scroll.** A cell's target is the day row's id, `"seam-\(index)"`, in both layouts. `SpineFeedContext.onGoDay: (Int) -> Void`; `SpineWeekView` holds a `DayGoRequest(day:seq:)` and in `.task(id:)` calls `proxy.scrollTo(id, anchor: .top)` (animated 0.35 s ease-in-out, instant under Reduce Motion; a scroll target in the `LazyVStack`'s `ForEach` is realised by `scrollTo`), then moves VoiceOver focus to the day line through `@AccessibilityFocusState var dayFocus: Int?`.
9. **VoiceOver.** One element per cell, label `SpineCopy.calendarDay`: "Thursday 5, two pebbles, amused" (weekday and day by template `EEEEd`; the pebble count with the existing `path.spine.summaryPebbles`, omitted at 0; the top pebble's emotion, omitted when blank); a still day "Tuesday 3, still"; a future day "Saturday 7" with no button trait. Marked and still cells are buttons with the hint `path.spine.calendarHint`. The calendar is one container labelled `path.spine.calendarA11y`.
10. **Dynamic Type and right-to-left.** Cells are a fixed seventh of the band; the initial and number cap at `.accessibility1` with `accessibilityShowsLargeContentViewer` per cell (the tiles' rule, D11). The label line grows freely and wraps. Objects scale as pictures (spec). The calendar is an `HStack` and follows the layout direction (Monday at the trailing edge in RTL); the badge sits top-trailing; the label line leads.
11. **The setting.** Key `path.layout`, values `rail` / `open`, **default `open`** from part D (the stored raw values are never renamed). Read in one place, `PathView` (`@AppStorage(PathLayout.storageKey)`), passed down `SpinePager` → `SpineWeekView` → the context. Written by a picker in a new "Path" section of `SettingsSheet`, directly after `homeSection`. Copy: section "Path" / "Chemin" (existing key); picker "Layout" / "Disposition"; values "With the rail" / "Avec le rail", "Without the rail" / "Sans rail".

## Global Constraints

- iOS 17, `@Observable`, Swift Testing, `os.Logger` on failure paths, `Color.pebbles.<role>` only (`ThemeLiteralsTests`), strings in `Localizable.xcstrings` with `en` and `fr` values and none `New` or `Stale`.
- **The rail layout is pixel-identical to today's Path.** Every existing reference suite is byte-identical before and after each part on CI: Spine feed, week, seam, contents, card, stone; PathVoice; WrapWeek; HeldCard (recto, turn, page, bare). A difference is a bug, never a re-baseline.
- New references are recorded on CI with the `rebaseline-ios-screenshots` label, once per part at its tip, only after CI shows the new references as the sole failures.
- Objects sit straight: no rotation, no overlap of the column's margins, no frames around them. `PathStrip` (the cairn strip above the pager) is untouched.
- The frame registry contract is unchanged: a slot reports its object's global frame (not the row's), hides while `registry.hidden == moment.id`, and forgets only its own frame on disappear.
- No refactor beyond what a task names. Data safety: no change (say so in each PR body). No Kritik finding ids in PR bodies.
- Simulator `iPhone 17 path`, `-derivedDataPath build/dd-path`; never wipe the global DerivedData. Test command, from `apps/ios`: `xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=iPhone 17 path' -derivedDataPath build/dd-path -only-testing:<target>`.

## Review Focus

1. **A day with eight moments**: one cell with the most intense stone and "8"; one label line, eight objects 28 pt apart; the reading day stays on that day while scrolling through it. Pinned by `eightMoments` (Task 2) and `crowdedDay` (Task 5).
2. **A week with none**: the week's line and its way to a first pebble, no calendar, no tiles, no mouth, in both layouts. Pinned by `emptyWeekHasNoCalendar` (Task 3).
3. **A very tall portrait object** (a 9:21 photo on an intensity-3 pebble): never taller than 400, never wider than the column, centred. Pinned by `tallPortraitCapped` (Task 4).
4. **Largest Dynamic Type** (`.accessibility5`): calendar cells keep a seventh each and cap their text; label lines wrap; nothing clips the objects. Pinned by `calendarAx2` (Task 3) and `openFeedAx2` (Task 5), and a device check at AX5.
5. **The held card closing back to a slot that scrolled off screen, or that moved** (a ratio settle, a pebble completed while the Path is open): the close fades when the registry has no frame, flies to the object's current frame when it has one; a completed bare moment keeps its row id, so its slot keeps its registry key and the calendar updates. Pinned by `openIdsSurviveCompletion` (Task 4), `completionUpdatesCell` (Task 2), `objectFrameIsCentred` (Task 4), and the simulator checks in Task 5.

---

### Task 1 (part A): The layout value and the slot on its own

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Spine/PathLayout.swift`, `apps/ios/Pebbles/Features/Path/Spine/Feed/SpineSlot.swift`
- Modify: `Spine/Feed/SpinePebble.swift` (context gains `layout`, `onGoDay`; the slot moves out), `Spine/Debug/SpineFixtureWeek.swift` (`context(_:page:width:wrap:layout:)`, default `.rail`)
- Test: `apps/ios/PebblesTests/Spine/PathLayoutTests.swift`

**Interfaces:**
- Produces: `enum PathLayout: String, CaseIterable, Identifiable { case rail, open }` with `static let storageKey = "path.layout"`, `static let fallback: PathLayout = .rail` (part D changes it), (`title` comes in part D with its strings). `SpineFeedContext.layout: PathLayout = .rail`, `SpineFeedContext.onGoDay: (Int) -> Void = { _ in }`. `struct SpineSlot: View` — `init(moment: MomentSummary, context: SpineFeedContext, slotFocus: AccessibilityFocusState<UUID?>.Binding?, onPress: @escaping () -> Void)`; it holds the button, the object-or-entry choice, the entry's frame reporting, the VoiceOver label, `SlotFocus`, the sort priority and the context menu exactly as `SpinePebble.slot` does after stack 3. `SpinePebble` keeps its stone, leader, press state and open timing and calls `SpineSlot(... onPress: pressSlot)`.

- [ ] **Step 1: Write the failing tests** — `storedValuesAreStable` (`PathLayout.rail.rawValue == "rail"`, `.open.rawValue == "open"`, `PathLayout.storageKey == "path.layout"`); `contextDefaultsToRail` (`SpineFixtureWeek.context(model, page: page).layout == .rail`).
- [ ] **Step 2: Run, expect failure** (`-only-testing:PebblesTests/PathLayoutTests`).
- [ ] **Step 3: Implement.** The slot move is a pure move: same modifiers in the same order, so the view tree under the button is unchanged.
- [ ] **Step 4: Prove no pixel moved.** Run `-only-testing:PebblesTests/References` on this commit and on its parent (a second worktree with its own derivedDataPath, one after the other) and compare the failing set and the produced images' bytes for every suite listed in Global Constraints. Expected: identical.
- [ ] **Step 5: Lint** (`swiftlint` on the touched files) **and commit** — `feat(ios): a layout value for the path, the slot on its own`

### Task 2 (part B): The week calendar's cells

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Spine/Logic/WeekCalendar.swift`
- Modify: `Spine/SpineCopy.swift`, `Spine/Logic/SpineDates.swift`, `Resources/Localizable.xcstrings`
- Test: `apps/ios/PebblesTests/Spine/WeekCalendarTests.swift`

**Interfaces:**
- Produces:
  - `struct WeekCalendarCell: Identifiable, Equatable` — `index: Int` (0 Monday … 6), `date: Date`, `state: State`, `pebbles: Int` (completed moments), `isReading: Bool`; `id` is `index`. `enum State: Equatable { case future, still, marked(top: MomentSummary, count: Int) }`. `var target: String?` — `"seam-\(index)"` unless `.future`. `var badge: String?` — nil under 2, `"\(count)"` to 9, `"9+"` above.
  - `enum WeekCalendar { static func cells(weekStart: Date, days: [SpineDay<MomentSummary>], readingDay: Int?, calendar: Calendar) -> [WeekCalendarCell] }` — always seven; a day missing from `days` is `.future`; `isReading` is `readingDay ?? days.first?.index`.
  - `SpineDates.weekdayDay(_ date: Date, calendar: Calendar, locale: Locale) -> String` (template `EEEEd`: "Thursday 5", "jeudi 5").
  - `SpineCopy.calendarDay(_ cell: WeekCalendarCell, emotion: String?, calendar: Calendar, locale: Locale, dateLocale: Locale) -> String`, `SpineCopy.calendarHint(locale:)`, `SpineCopy.calendarA11y(locale:)`. Keys `path.spine.calendarDay` ("%1$@, %2$@" — the clauses joined by the list's comma), `path.spine.calendarHint` (en "Goes to this day", fr "Va à ce jour"), `path.spine.calendarA11y` (en "The week's days", fr "Les jours de la semaine").

- [ ] **Step 1: Write the failing tests** over the fixture week (`SpineFixtureWeek.model()`, its `page.week.days`) and hand-built days:
  - `fixtureWeek`: seven cells, indices 0…6; for each fixture day `count == day.moments.count` or `.still` when it is still.
  - `mostIntenseWins`: intensities 1, 3, 2 → `top` is the 3.
  - `tieKeepsReadingOrder`: two intensity-3 pebbles → the earlier.
  - `bareNeverBeatsPebble`: a bare moment at 08:00 then an intensity-1 pebble → the pebble; `count == 2`, `pebbles == 1`.
  - `bareOnlyDay`: two bare moments → `.marked(top: first, count: 2)`, `pebbles == 0`.
  - `eightMoments`: eight on Thursday → `count == 8`, `badge == "8"`; twelve → `"9+"`; one → nil.
  - `futureDays`: the current week with today Wednesday (days 0…2 given) → cells 3…6 `.future`, `target == nil`; an empty today is `.still`, `target == "seam-2"`.
  - `readingDefaultsToFirstDay`: `readingDay: nil` → only cell 0 has `isReading`.
  - `completionUpdatesCell`: a day of one bare moment, rebuilt after that moment gains an intensity-2 pebble → `pebbles == 1`, `top.pebble != nil`.
  - `voiceOverLabels` (en and fr): "Thursday 5, two pebbles, amused" / "jeudi 5, deux galets, amusé"; a still day "Tuesday 3, still" / "mardi 3, calme"; a future day "Saturday 7"; a bare-only day "Friday 6" with no count and no emotion.
- [ ] **Step 2: Run, expect failure** (`-only-testing:PebblesTests/WeekCalendarTests`).
- [ ] **Step 3: Implement.** Pure; no view, no model access.
- [ ] **Step 4: Run, expect PASS; run `SpineStringsTests`** (catalog keys present in both languages).
- [ ] **Step 5: Commit** — `feat(ios): the week calendar's days`

### Task 3 (part B): The week calendar on the page

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Spine/Opening/WeekCalendarView.swift`
- Modify: `Spine/SpineWeekRows.swift` (`SpineRow.calendar`; `verso` emits it under `.open` when the page has contents), `Spine/SpineWeekView.swift` (`DayGoRequest`, `dayFocus`, `onGoDay`), `Spine/SpineLayout.swift` (`SpineLayout.Calendar`)
- Test: `PebblesTests/Spine/SpineWeekRowsTests.swift`, `PebblesTests/References/SpineCalendarReferences.swift`

**Interfaces:**
- Consumes: `WeekCalendar.cells`, `WeekCalendarCell.target`, `SpineCopy.calendarDay`, `StoneSeal(moment:palette:size: .contents)`.
- Produces: `case calendar` in `SpineRow` (id `"calendar"`); `SpineWeekRows.verso(_ page: SpinePage, wrap: WeekWrap?, layout: PathLayout = .rail) -> [SpineRow]` (and `days`/`closing` gain the same defaulted parameter); `struct WeekCalendarView: View { init(cells: [WeekCalendarCell], palette: (MomentSummary) -> EmotionPalette?, onGo: (Int) -> Void) }`. `SpineLayout.Calendar`: band inset `20` each side, inner padding `12` vertical / `4` horizontal, corner `16`, fill `Color.pebbles.surfaceContainerLow`; stone box `28` tall, `StoneSeal` `.contents`; initial (`.dayLetter`, `outline`) `6` below the box, number (`.contentsTime`, `onSurface`) `2` below; badge `.contentsTime` at 0.8 scale on a `surface` capsule, top-trailing of the box offset (6, −4); an empty day a dashed circle 18 pt (`StrokeStyle(lineWidth: 1, dash: [2, 3])`, `outlineVariant`); the reading dot `readingDot` 4 below the number.

- [ ] **Step 1: Write the failing tests**:
  - `SpineWeekRowsTests.openVersoHasCalendar`: `verso(page, wrap:, layout: .open)` is `[.line, .calendar, .tiles]` with tiles, `[.line, .calendar]` without; under `.rail` unchanged (`[.line, .tiles]`).
  - `emptyWeekHasNoCalendar`: an empty current week under `.open` is `[.line]`, `days` empty, `closing` empty.
  - References (`SpineCalendarReferences`, paper and night): `calendarFixture` (the fixture week, reading day 3), `calendarCurrentWeek` (today Wednesday: three days drawn, four future), `calendarCrowded` (Thursday of eight), `calendarAx2` (`.accessibility2`), `calendarRTL` (`.environment(\.layoutDirection, .rightToLeft)`).
- [ ] **Step 2: Run, expect failure** (the references report missing images).
- [ ] **Step 3: Implement.** The row reads the page through `context`; tap calls `context.onGoDay(index)`; `SpineWeekView` performs the scroll and the VoiceOver focus (Decision 8). The day rows' ids are untouched.
- [ ] **Step 4: Check on the simulator** with the Spine lab (fixture page, layout forced to `.open` in the lab's context): a tap on a realised and on an unrealised day lands that day's row at the top; VoiceOver reads one element per day, then lands on the day.
- [ ] **Step 5: Push; record the new references with the label once CI shows them as the only failures; commit** — `feat(ios): the week calendar for the path without the rail`

### Task 4 (part C): The open rows and their geometry

**Files:**
- Modify: `Spine/SpineLayout.swift` (`SpineLayout.Open`, `column(width:layout:)`), `Spine/SpineWeekRows.swift` (`days(_:only:layout:)` pads), `Spine/Opening/WeekMouth.swift` (no rail stub under `.open`)
- Create: `apps/ios/Pebbles/Features/Path/Spine/Feed/DayLine.swift`
- Test: `PebblesTests/Spine/SpineLayoutTests.swift`, `PebblesTests/Spine/SpineWeekRowsTests.swift`

**Interfaces:**
- Produces: `SpineLayout.Open` with `margin 20`, `maxColumn 330`, `feedTop 12`, `dayTop 40`, `labelGap 14`, `objectGap 28`, `dayBottom 34`; `static func column(width:) -> CGFloat`; `static func objectX(width: CGFloat, objectWidth: CGFloat) -> CGFloat` (`(width − objectWidth) / 2`, floored at `margin`); `static func objectSize(intensity: Int, aspect: CGFloat, column: CGFloat) -> CGSize` (width `min(column, cap(intensity) × aspect)`, height `width / aspect`, so height ≤ `CardSizes.cap(intensity)`; use stack 2's own sizing if it already gives this, and test that instead). `SpineLayout.column(width:layout:)` (rail: today's; open: `Open.column`). `struct DayLine: View { init(date: Date, isStill: Bool) }`: weekday (`.dayWeekday`) then numeral (`.dayNumeral`) on one baseline at the leading margin, the still word after " · " when still; one header element, label `SpineDates.longDay` and value still, as `DaySeam`. `SpineWeekRows.days(_:only:layout:)`: the same `.seam` / `.pebble` cases and ids; bottom pads under `.open` are `objectGap` inside a day, `dayTop` before the next day, `dayBottom` after the last.

- [ ] **Step 1: Write the failing tests**:
  - `openColumn`: 330 at 393, 330 at 440, 335 → 330 at 375 (`min`), 280 at 320.
  - `objectFrameIsCentred`: `objectX(width: 393, objectWidth: 250) == 71.5`; an object as wide as the column sits at 31.5; never under 20.
  - `tallPortraitCapped`: `objectSize(intensity: 3, aspect: 9/21, column: 330)` has height ≤ 400 and width ≤ 330; intensity 1 ≤ 330 tall.
  - `openPads`: the fixture week under `.open` → 28 inside a day, 40 before the next day, 34 under the last.
  - `openIdsSurviveCompletion`: the row ids of a page under `.rail` equal those under `.open` minus `"calendar"`; a bare moment's row id is unchanged after it gains a pebble.
  - `railUnchanged`: `days(page)` equals `days(page, layout: .rail)` row for row (ids and pads).
- [ ] **Step 2: Run, expect failure** (`-only-testing:PebblesTests/SpineLayoutTests`, `SpineWeekRowsTests`).
- [ ] **Step 3: Implement.** `SpineRowView` sends `.seam` to `DayLine` under `.open` (no seam pad); still the `DayMark` on every row.
- [ ] **Step 4: Run, expect PASS; lint.**
- [ ] **Step 5: Commit** — `feat(ios): the open path's rows and measures`

### Task 5 (part C): The object row and the open page

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Spine/Feed/SpineObjectRow.swift`
- Modify: `Spine/SpineRowView` (in `SpineWeekRows.swift`), `Spine/SpineWeekView.swift` (no `SpineGround`, `Open.feedTop`, the go target), `Spine/SpineWeekStack.swift` (same), `Spine/Debug/SpineLabView.swift` (a Debug `PathLayout` picker, verbatim strings), `Spine/Debug/SpineFixtureWeek.swift` (`crowded`: eight moments on Thursday)
- Test: `PebblesTests/References/SpineOpenFeedReferences.swift`

**Interfaces:**
- Consumes: `SpineSlot`, `SpineLayout.Open`, `StonePressRequests.claim`, `StonePress`.
- Produces: `struct SpineObjectRow: View { init(moment: MomentSummary, context: SpineFeedContext, slotFocus: AccessibilityFocusState<UUID?>.Binding?) }` — the slot centred (an object) or leading at the margin (an entry), `frame(maxWidth: .infinity)`, no stone, no leader; a slot press opens the recto at once (as today's `pressSlot`); it claims press requests and plays the nudge (Decision 4). The object reports its own frame (it is `SpineCard`'s or the entry's `onGeometryChange`, unchanged inside `SpineSlot`), so the flight's source rect is the object. VoiceOver: the slot alone, with the stone's description as its label (today the stone and the slot both read it; the open row has one element per moment).

- [ ] **Step 1: Write the references** (paper and night, 393 wide, `SpineWeekStack` with `layout: .open`): `openMonday`…`openSunday` (the feed suite's slices), `openVerso` (line, calendar, tiles), `crowdedDay` (Thursday of eight), `openFeedAx2` (Monday at `.accessibility2`), `openRTL` (Monday right-to-left).
- [ ] **Step 2: Run, expect failure** (missing images).
- [ ] **Step 3: Implement.** `perform` under `.open`: one `scrollTo(momentId, anchor: .center)`, then the press request after `StoneMotion.goPressDelay` (none under Reduce Motion).
- [ ] **Step 4: Check on the simulator**, lab and real Path with the lab picker on `.open`: open an object and close it (flies to the object, slot hidden in flight); open, scroll the page under it by a completion reload (complete a bare moment from its page) and close (flies to the new frame); open the first object, scroll its row out of the lazy stack behind it (a contents-list go to Sunday), close after the row left the lazy stack (fades); a contents-list tap nudges the object and does not open it; 20 pebbles scroll without a hitch (`SpineFixtureWeek.dense`).
- [ ] **Step 5: Prove the rail untouched** (Task 1 Step 4's comparison against the part's parent); push; record the new references with the label; commit — `feat(ios): the path without the rail`

### Task 6 (part D): The setting, and the open layout by default

**Files:**
- Modify: `Spine/PathLayout.swift` (`fallback = .open`, `title`), `Features/Path/PathView.swift` (`@AppStorage(PathLayout.storageKey) private var layout = PathLayout.fallback`), `Spine/SpinePager.swift` and `Spine/SpineWeekView.swift` (a `layout` parameter into the context), `Features/Profile/Sheets/SettingsSheet.swift` (`pathSection` after `homeSection`), `Resources/Localizable.xcstrings`
- Test: `PebblesTests/Spine/PathLayoutTests.swift`

**Interfaces:**
- Consumes: everything above.
- Produces: `PathLayout.title`: `.rail` "With the rail" / "Avec le rail", `.open` "Without the rail" / "Sans rail". `pathSection`: `Section { Picker(selection: $pathLayout) { … } label: { Text("Layout") } }` with header `Text("Path")`, styled as `homeSection`'s picker (`.tint(Color.pebbles.primary)`, `.pebblesListRow(position: .single)` — check the helper's case name). "Layout" fr "Disposition".

- [ ] **Step 1: Write the failing tests**: `defaultIsOpen` (`PathLayout.fallback == .open`); `unknownStoredValueFallsBack` (`PathLayout(rawValue: "frames") ?? .fallback == .open`, so a passe-partout value from a later build reads as open); `titlesLocalised` (both titles resolve in `en` and `fr` to the strings above).
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement.** `SpineFeedContext.layout`'s own default stays `.rail`, so every reference keeps rendering the rail unless it asks.
- [ ] **Step 4: Prove the rail is today's Path**: the comparison of Task 1 Step 4 against the stack's base (main before part A): every listed suite byte-identical. Then on the simulator switch the setting both ways with the Path open on another tab: the pager redraws in place, focus week and reading day kept.
- [ ] **Step 5: Confirm no `New` or `Stale` entry in the catalog; commit** — `feat(ios): choose the path's layout in settings`

### Task 7: Submit, device pass, records

- [ ] **Step 1:** `gh stack init` with the four branches in order; a fix to a lower part is made there (`gh stack down`, commit, `gh stack rebase --upstack`). `gh stack submit --auto`; each PR: title from the table, body `Part of #1743` (D: `Resolves #1743`, or the part 3 issue), key files, `Data safety: no change`, labels and milestone inherited from the issue after the maintainer confirms.
- [ ] **Step 2: Device pass against board j** on the maintainer's iPhone, side by side (j2 for the column, j3 `_tmp-j3-0` for the calendar), both schemes, AX5, VoiceOver order: week line, calendar (seven days), tiles, then per day its line and its objects. Write what differs in the PR thread; do not tune unasked.
- [ ] **Step 3: Arkaik** through `arkaik-mcp`: the Path view's acceptances for the week calendar and the layout setting to `development` at pick-up (the App moves them on); the Settings view gains the Path layout choice. If the tools are unavailable, say so and stop. Never touch `docs/arkaik/bundle.json`.
- [ ] **Step 4: Decision log**: append "The Path's layout is a per-device choice; the rail stays drawn pixel-identical" (2026-12-14 onward). Drop one build-journal pebble (`--collection iOS`, `--size medium`, `--valence highlight`).
- [ ] **Step 5:** Merge is the maintainer's: retarget before merging per the stack notes, `gh stack merge --yes --squash` only on their explicit go.
