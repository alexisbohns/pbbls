# Three stitches, and one for each person: Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Drawings on cotton are sewn in one of three stitches that can be told at a glance, names are sewn in fine thread, and each user chooses the stitch of each of their people.

**Architecture:** The cloth package gains the three stitches, one a drawing, and an alphabet of thread: the centre line of every letter, worked out once from the app's font and kept as data. A name is then thread like a drawing. The choice is a column on `souls`.

**Tech Stack:** `@pbbls/cloth` (TypeScript, GLSL to Metal), SwiftUI iOS 17, Supabase.

**Spec:** `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`, sections C4 and C5, as changed here. Pictures and trial code: `docs/superpowers/specs/assets/2026-12-31-stitches/`.

**Status, 2026-12-31:** approved by the maintainer, proposals included. **Parts A and B are merged** (#1969, #1996, #1999; main at `e4f5c4056`), and the maintainer approved the band and the cover on the iPhone 15. **Next: Part C**, on their word. Start at "Resume here".

## Resume here

1. Read this plan, then Tasks 4 and 5 of `2026-12-30-pebble-band.md`, whose sizes this plan replaces.
2. Branch `feat/1966-pebble-band-ios` from main. Open the PR without merging it: each merge needs the maintainer's own yes, and so does the migration's push of Part D.
3. In Part C, settle the tag with a photo. Its foot does not cover the band under the print: two known issues in `PebbleBandFootTests` hold it, and go once it is right. Show the maintainer before giving the tag a figure of its own.
4. Measure what never was: the frames while a pebble opens and while its band scrolls, on the iPhone 15 (table of Task 5).

Users see the new cover and the smaller lone tag with the next TestFlight build. The band and the choice of stitch are in the lab only: Settings → Developer, or the launch arguments `--band --band-stitch back|stem|satin|mix --band-object <slug> --band-no-photo --band-scripts`, and `--cover` for the month.

**Owed by hand, by the maintainer, signed in:** a past month opened from Home, and swiping between months; throwing the cover away and back; VoiceOver; the faint ring outdoors; sign out, sign in, then a month: nobody else's names. A measure on the iPhone XR, once they have registered it.

## Why

On the iPhone 15 the maintainer refused the band of `2026-12-30-pebble-band.md`: drawings stood in the object's shadow, the navy thread was too dark and drew the eye, names looked like fat text with a drop shadow, and nothing read as sewing. From four trials they kept the fine names and three stitches, and asked that the user choose one for each person.

## Decisions

- **S1. Three stitches:** back stitch (`back`), stem stitch (`stem`), satin stitch (`satin`). French: point arrière, point de tige, passé plat.
- **S2. The stitch belongs to the user's own person**, like their name and drawing. It is private to its owner, and no cross-user projection carries it.
- **S3. Everyone starts in back stitch**: it reads as sewing at first sight, and a choice then shows.
- **S4. Free.** Karma buys the colours of patches, not the way to draw someone.
- **S5. A patch keeps its own thread.** The stitch shows on drawings sewn on cotton only.
- **S6. Names are always in fine stem stitch**, a shade darker than the drawings by day, so that they stay readable (4.5 to 1).
- **S7. The letters' centre lines are data, not worked out on the phone.** The trial's method takes too long in the phone's script engine, and kept data can be looked at and corrected letter by letter. A name with a sign the alphabet lacks (Arabic, Chinese…) is sewn whole from the font, as today, in the new colour and with a lighter relief.
- **S8. The month's cover changes with the band**, since both use the engine. The maintainer sees it on the phone before any merge.
- **S9. The lone tag is 72 % of the width, centred**, on iPhone, then on Android (#1998). Only the page changes: on the Path the height cap already held the tag at 56 to 68 % of the column, and its size there stays the same.

## Parts

| Part | What | Users see it |
|---|---|---|
| A, merged | The engine: three stitches, the alphabet, colours; the band and the cover in the lab. Stops for the maintainer's eye on the iPhone 15 | the cover, once merged |
| B, merged | The lone tag, on its own | yes |
| C, next | The band on the real page: Tasks 4 and 5 of `2026-12-30-pebble-band.md`, with this plan's sizes | yes |
| D | The choice: the column, then the person's sheet on iPhone | yes |
| E | The choice on Android and the web, once they have cloth. Until then they keep the column untouched | later |

Each merge, and the migration's push, needs the maintainer's own yes.

## Global Constraints

- Band: 150 high, its first 24 behind the object's foot. Drawings 48 wide, centred 84 from the top: 36 clear under the object. Names' baseline at 132.
- Thread by day: `[82, 104, 150]`; names 0.72 of it. By night: `[232, 221, 200]`, names the same.
- Stitches, at a drawing of 48: back, one every 5.2 points, 0.95 of today's width; stem, every 3.3, 1.05; satin, 1.35 wide, a thread every 1.02. A whole number of back stitches goes in each line, and a line never starts or ends on a gap.
- Names: Ysabeau 500, 17 points, letter spacing 0.35, thread 0.72 in radius, stem stitch every 1.9.
- The trial's shader is the reference for the look. The engine must match its pictures, by day and by night.
- Contrast on the finished picture, as `pictures` measures it: names 4.5 to 1, drawings 3 to 1.
- Nothing runs at rest. Limits on the iPhone 15 are those of the cover and of C2. If one is missed, stop and show the figures.
- The sand, the patches and the tongues do not change.
- Every PR body says `Data safety: no change`: a stitch is a display choice, stored with a person already declared.

## Review Focus

1. A drawing of dots or very short lines in each stitch: visible, never only a hole.
2. A dense scribble: still legible in satin, the widest.
3. Names with accents, ligatures, an apostrophe, two scripts, or a letter the alphabet lacks.
4. A cloth cut in columns through a name: no seam.
5. An app that does not know the column: it never erases a choice when it saves a person.

## Part A

### Task A1: The three stitches

**Files:** `packages/cloth/src/{types,plan,colours,thread}.ts`, `src/glsl/{sewn,cotton,light}.ts`, `scripts/ios/*`, their tests.

**Produces:** `type Stitch = "back" | "stem" | "satin"`; `Mark.stitch: Stitch`; the shader reads a mark's stitch from `uPens`.

- [x] Tests first: each stitch reaches its mark's uniform; a stroke of 12 points in back stitch holds a whole number of stitches; a dot is drawn in all three; patches and tongues give the same bytes as before.
- [x] Port the trial's `sew`, without its switches. The drawings' bounds take the wider satin thread.
- [x] Generate, then set each picture beside the trial's, by day and by night, with the nine difficult drawings in the three stitches.

### Task A2: The alphabet of thread

**Files:** `packages/cloth/scripts/write-letters.ts` (from the trial's `lines`), `packages/cloth/src/data/letters.json`, `src/letters.ts`, tests.

**Produces:** `linesOf(text: string): { strokes, width } | null`, null when a sign is missing; names become marks of thread.

- [x] Every letter, digit and sign of name punctuation the font holds, precomposed accents included, as lines in thousandths of the letter's size, with the kerning of pairs.
- [x] A page that shows the whole alphabet, sewn. The agent looks at each letter and corrects the ones whose line is wrong: spurs, broken bowls, lost dots.
- [x] Tests: "Grand-Maman", "Zoé", "Øystein", "D'Arcy", "Łukasz" have lines; "李" gives null; a dot over an i is a knot.
- [x] Say what the data weighs, and what it adds to opening the script.

### Task A3: The iPhone, in the lab

**Files:** `Features/Cloth/Engine/*`, `Features/Path/Card/Band/*`, `CoverBand`, both benches, their tests.

- [x] Names go as text to the script, which gives their widths and thread. The first frame still knows every width without opening the script: Swift holds the alphabet's widths.
- [x] The band takes this plan's sizes, and `Size` goes. The tag with a photo is judged again: its hem now shows as on every object narrower than the band.
- [x] The bench chooses a stitch for everyone, or one of each in turn.
- [x] Raise the pictures' key. Measure the band of six and the cover on the iPhone 15.
- [x] Open the PR, install it, and **stop**: the maintainer judges the band and the cover.

## Part B: the lone tag

- [x] `TagAssembly.layout(ratio: nil)`: the tag is 72 wide, centred, its loop and measures with it. Look at it on the Path, on the page, in the lab and in print. The tag with a photo does not move. An issue for Android's mirror.

## Part C: the band on the page

- [ ] Tasks 4 and 5 of `2026-12-30-pebble-band.md`, with the band's top 24 above the object's foot, and the tag with a photo (see "Resume here").

## Part D: the choice

- [ ] Migration: `souls.stitch text not null default 'back' check (stitch in ('back', 'stem', 'satin'))`. A plain column, written by its owner like the name. The apps read it with the person's row, so `souls_by_presence`, which gives ids only, does not change. The harnesses prove that another user reads neither the row nor the column.
- [ ] The person's sheet on iPhone, under the glyph: three pieces of cotton with **their own drawing** sewn in each stitch, the chosen one marked. VoiceOver says its name. Text in French and English.
- [ ] A change shows on the band and the cover at once, without a blink.
- [ ] Tests with a payload that lacks the column, and with a stitch the app does not know: both read as back stitch, and saving the person's name leaves the column as it was.

## Measured on the iPhone 15, 2026-12-31

Release build, three runs: two on a fresh install, one on an app measured before. The first drawing, then the median and the longest of the next ones.

| Piece | First | Median | Longest | Limit, first |
|---|---|---|---|---|
| Band of six | 40 to 50 ms | 31 to 40 ms | 53 ms | 100 ms |
| Band of twelve | 63 to 72 ms | 42 to 43 ms | 72 ms | 100 ms |
| Band of the cover, the first cloth drawn in a launch | 98, 98 and 104 ms | 19 to 21 ms | 37 ms | 100 ms |

- The cover opens with no late frame, 17 ms at most, with 24 and 60 pebbles, new and kept.
- Read back from the store, a band takes under 9 ms, and drawing takes 17 to 25 MB above rest, for a limit of 40.
- The very first drawing sits on its limit. It was 98 ms before this work. The 104 came on the app measured before, so a fresh install is not the cause: it is the first cloth of a launch, and only when its picture is not kept yet. The maintainer knew the figures when they merged.
- The bench draws bands at their former size, so its figures are indicative until Part C measures the real ones.

## Lessons learned

- **An aspect also sets a size.** The Path gives an object its width from its aspect, under a height cap. Shrinking the tag inside its frame made the frame wider there, and the tag kept its size. Work out both hosts before promising a figure.
- **Finer names are wider.** Sewn names took more room than the font's, enough for a full cover to lose its last person. The least gap between two people on the cover went from 10 to 6 points.
- **Letters as data pay twice.** Swift knows every width on the first frame without opening the script, and a letter can be corrected by hand (`letters-by-hand.json`).
- **Known and left as they are:** a drawing made of one dot is a very small knot, a small dot in back stitch looks like a comma, and names the alphabet lacks (Chinese, Arabic) are slightly darker by day.
