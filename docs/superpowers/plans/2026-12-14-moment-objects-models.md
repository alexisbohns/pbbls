# Moment objects, models (part 2, stack 2 of 4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The shared pebble forms and the five models (`instant`, `old-print`, `tag`, `telegram`, `cassette`), each one SwiftUI view drawn at Path size and opened size, registered in `MomentObjects.all` and visible in the Debug lab. No picker, no rail change, no data change.

**Architecture:** Each model is a `MomentObject` (stack 1) laid out in object units `u = width / 100`, so the Path and the opened page draw the same picture at two scales. Materials are drawn in code from small memoised noise images and flattened with `.drawingGroup()`; physical colours live in per-model palettes built through one allowlisted hex builder. The pebble appears in three shared forms (ink stamp, postmark, laid stone) built from the existing stone silhouette and glyph, each keeping the four signs. Hosts learn to draw a model that brings its own ground (no card shell) and to turn it to the existing verso at the object's width.

**Tech Stack:** SwiftUI (iOS 17), Canvas, Swift Testing, reference images (`ReferenceImage.assertMatches`), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` ("What was learned", "Part 2 — models": "The contract", "The five models"). Builds on `docs/superpowers/plans/2026-12-14-moment-objects-foundations.md` (stack 1). Boards: `apps/ios/build/card-exploration/` (git-ignored): `l/` l1 prise 1 and l5, `g/` g6, `f/` f2, `h/` h7, `k/` k2 and k3, `i/` i5.

## Parts of this stack (bottom to top)

| Part | Branch | PR title | Tasks |
|---|---|---|---|
| 1 | `feat/1751-ios-object-forms` | `feat(ios): the pebble forms for moment objects` | 1, 2, 3 |
| 2 | `feat/1751-ios-object-instant` | `feat(ios): the instant print model` | 4 |
| 3 | `feat/1751-ios-object-old-print` | `feat(ios): the old print model` | 5 |
| 4 | `feat/1751-ios-object-tag` | `feat(ios): the tag model` | 6 |
| 5 | `feat/1751-ios-object-telegram` | `feat(ios): the telegram model` | 7 |
| 6 | `feat/1751-ios-object-cassette` | `feat(ios): the cassette model` | 8 |

Issue #1751 (iOS, "M64 · New Path"); it builds on #1743. Every branch carries `-ios` (Vercel quota).

## Global Constraints

Rules verbatim from the spec's "What was learned":
- **A moment is a small assembly**: the photo (an object of its own), the pebble, and sometimes a third object (tag, ticket, card) that never contains the photo. Without a photo, the third object and the pebble remain.
- **The pebble keeps four signs in any form**: its shape (rough, soft, faceted), its colour, its symbol (the glyph), and its dark or luminous side (negative or positive). An ink stamp, a postmark, a wax seal or a sticker is a valid pebble if all four read. A real stone is never pinned, clipped or stuck on paper.
- **No ripples.** The rings around a stone are not part of it. A real stone is drawn with its own shadow only.
- **Fasteners really fasten.** A string is knotted, a clip grips both sheets. No rubber band; tape only fixes a photo to the ground.
- **Type**: dates in mono; handwriting only in Caveat (the app's own hand), sparingly; people shown by their glyphs with their names.
- **Nothing appears on the object at opening.** A model may carry a few lines of the note from the Path on; the full note is on the page below.
- An instant is a photo: no photo, no instant.

Binding decisions for every task:
- A model draws a snapshot; no `Task`, no state machine, no service (spec anti-goal). The only `@State` allowed is the photo a model fetched itself (`ObjectPhoto`).
- One view per model: every measure is a multiple of `u = width / 100` (the object's own width). No size branch on "Path or opened". Object text never scales with Dynamic Type (`Scaling.none`): the object is a picture and carries one full VoiceOver label.
- People: a fixed count per model (`ObjectPeople.namedInFull`, given per task), never the host's `namedInFull`, so both sizes name the same people.
- Colours: inks and chrome through `Color.pebbles` roles; physical materials (paper, kraft, plastic, string, metal, printing inks on those materials) through the model's palette enum, built with `ObjectMaterials.hex(_:_:)` (the only literal; one allowlist entry, Task 2). The pebble's colour always comes from its `StonePalette` (`SpineColors.palette`, `.spot`, `.deep`).
- Night: materials are multiplied by `ObjectMaterials.dim(scheme)` (`0xDBDBDB` at night, white by day) and the cast shadow is `ObjectMaterials.cast(scheme)` (`0x463016` at 0.30 by day, black at 0.62 at night, the magnéto's values); inks are unchanged. The board is paper only: night is approved on the device.
- Performance: noise textures are made once per (kind, seed) as `CGImage` and memoised, never inside a `Canvas` closure (the `PostmarkNoiseImage` rule). Each model's view ends with `.drawingGroup()` under its accessibility modifiers, so a still object is one layer while the Path scrolls. No `TimelineView`, no blur over a photo.
- Right-to-left: objects mirror with the layout direction (built with leading/trailing); text keeps natural alignment. Physical parts drawn in a `Canvas` are symmetric or mirrored by the layout.
- Strings: model names and VoiceOver phrases in `Localizable.xcstrings`, en and fr; words printed as part of a material ("STOP", "A") are `Text(verbatim:)`. Dates through `SpineStrings.dateLocale` formats, never a pinned locale.
- iOS 17, `@Observable` where state exists, Swift Testing, `os.Logger` (category `objects`) on every failure path. No refactor beyond what a task names. Data safety: no change.
- Tests: from `apps/ios`, `xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=iPhone 17 cards' -derivedDataPath build/dd-cards -only-testing:PebblesTests/<Suite>`. Lint: `npm run lint --workspace=@pbbls/ios`. New reference PNGs are recorded on CI with the `rebaseline-ios-screenshots` label, one part at a time; existing suites must stay byte-identical (iOS references fail locally on untouched main: compare against a baseline run of the parent commit, never re-baseline locally).

## Review Focus

1. **A very long title with eight souls** on the instant and the tag (the margin and the tag hold a fixed height): the title shrinks to 0.75 then truncates, people fold into "& N others", nothing leaves the paper. Pinned by `instantLongest` (Task 4) and `tagLongest` (Task 6).
2. **Extreme photo ratios** (a 4:1 panorama, a 1:3 screenshot): the photo is cropped to a ratio clamped to 0.5…2, the object never grows past the Path height cap. Pinned by `aspectClampsRatio` in Tasks 4–6 and `pathHeightIsCapped` in Task 2.
3. **Largest Dynamic Type** (`.accessibility5`): the object is the same size and draws the same as at `.large`. Pinned by `objectRanksDoNotScale` (Task 2) and the `ax5` reference in Task 4.
4. **Right-to-left**: the stamp moves to the leading corner, text aligns to its start, nothing overlaps. Pinned by one `rtl` reference per model (Tasks 4–8).
5. **A pebble without a glyph, and an emoji-only title**: the stamp keeps silhouette, colour and side with no glyph; the emoji falls back to the system face in the hand line without clipping. Pinned by `markWithoutGlyph` (Task 3) and `instantEmojiTitle` (Task 4).

---

### Task 1 (part 1): Contract extensions and hosts that draw a model

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Objects/MomentObject.swift`, `MomentObjectSnapshot.swift`, `ClassicObject.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Spine/Feed/SpineCard.swift`, `SpinePebble.swift`, `apps/ios/Pebbles/Features/Path/Card/PebbleCard.swift`
- Create: `apps/ios/Pebbles/Features/Path/Objects/Forms/ObjectSizes.swift`
- Test: `apps/ios/PebblesTests/Objects/MomentObjectContractTests.swift`, `ObjectSizesTests.swift`, `StubObject.swift`; `apps/ios/PebblesTests/References/ObjectHostReferences.swift`

**Interfaces:**
- Consumes (stack 1): `MomentObject`, `MomentObjectSnapshot(summary:ratio:)`, `MomentObjectNeeds`, `MomentObjectContext`, `MomentObjects.all/resolve`, `ClassicObject`.
- Produces:
  - `MomentObject` gains `static var displayName: LocalizedStringResource` and `static var wearsCardShell: Bool` (extension default `false`; `ClassicObject` returns `true`, name "Card" / "Carte").
  - `MomentObjectSnapshot` gains `stoneSeed: UInt32` (`StableHash.seed(pebble?.id ?? id)`, the seed `SpineStone(moment:)` uses) and computed `valence: Valence` (`Valence.resolved(positiveness:intensity:)`).
  - `enum ObjectSizes`: `static let ratioRange: ClosedRange<CGFloat> = 0.5...2`, `static func clampedRatio(_ ratio: CGFloat?) -> CGFloat` (nil, non-finite or ≤ 0 → `CardSizes.pendingRatio`), `static func pathWidth(aspect: CGFloat, intensity: Int, column: CGFloat) -> CGFloat` = `max(min(share × column, CardSizes.cap(intensity) × aspect), min(CardSizes.minWidth, column))` with share 0.84 / 0.92 / 1.0 for intensity 1 / 2 / 3; `static func openedWidth(available: CGFloat) -> CGFloat` = `CardLayout.cardWidth(available:)`.
  - Hosts take `var model: (any MomentObject.Type)? = nil` (nil resolves from the snapshot; references and the lab pass one).

- [ ] **Step 1: Write the failing tests.** `MomentObjectContractTests`: `onlyClassicWearsTheShell` (every type in `MomentObjects.all` except `ClassicObject` returns false); `displayNamesAreUnique`; `seedMatchesSpineStone` (a fixture summary's `stoneSeed == StableHash.seed(pebble.id)`, and the blank moment's equals `StableHash.seed(id)`); `valenceMatchesPebble`. `ObjectSizesTests`: `clampedRatio(nil) == 1`, `clampedRatio(4) == 2`, `clampedRatio(0.2) == 0.5`, `clampedRatio(.nan) == 1`; `pathWidthNeverExceedsColumn` (aspect 0.5…3, intensity 1…3, column 361: width ≤ 361); `pathHeightIsCapped` (aspect 0.5, column 361: `width / aspect ≤ CardSizes.cap(i)` for i in 1…3); `pathWidthGrowsWithIntensity` (aspect 1.3: w1 < w2 ≤ w3).
- [ ] **Step 2: Run, expect failure** (`MomentObjectContractTests`, `ObjectSizesTests`).
- [ ] **Step 3: Implement the contract additions and `ObjectSizes`.**
- [ ] **Step 4: Hosts.** In `SpinePebble`, a resolved model other than `ClassicObject` draws through `SpineCard` even without a photo (the photo-less entry stays for classic only; update stack 1's comment there). In `SpineCard`, a model with `wearsCardShell == false` is drawn bare (no `SpineCardShell`) at `ObjectSizes.pathWidth(aspect: model.aspect(for: snapshot), intensity:column:)`, keeping every host modifier (frame reporting, hide-while-open, ratio easing, flight). In `PebbleCard`, such a model drops the outer shell: `FaceStack`'s first subview is the model at `width`, its second `SpineCardShell { CardVerso(...) }` at the same width; `FaceStack` already makes the verso as tall as the taller face, so the shared back is the object's width and at least its height. The object element takes the title focus binding (`.accessibilityFocused(focus, equals: .title)`).
- [ ] **Step 5: Host references.** `StubObject` (tests target only): a 1 pt `Color.pebbles.outline` rectangle at aspect 1.5, needs `.either`, `wearsCardShell == false`. `ObjectHostReferences`: `spineStub`, `heldStubRecto`, `heldStubVerso` (turned with progress 1), paper and night.
- [ ] **Step 6: Prove the classic path did not move:** run `-only-testing:PebblesTests/References` on this commit and its parent (second worktree, own derivedDataPath, sequentially); the Spine, HeldCard and Path suites are byte-identical. Lint.
- [ ] **Step 7: Commit** — `feat(ios): hosts draw a moment object that brings its own ground`

### Task 2 (part 1): Materials, object type, photo, people, speech

**Files:**
- Create in `apps/ios/Pebbles/Features/Path/Objects/Forms/`: `ObjectMaterials.swift`, `ObjectGrain.swift`, `ObjectPhoto.swift`, `ObjectPeople.swift`, `ObjectSpeech.swift`
- Modify: `apps/ios/Pebbles/Theme/SpineType.swift`, `SpineTypeModifier.swift` (a mono face); `apps/ios/PebblesTests/ThemeLiteralsTests.swift` (one allowlist line); `Localizable.xcstrings`
- Test: `apps/ios/PebblesTests/Objects/ObjectSpeechTests.swift`, `ObjectTypeTests.swift`, `ObjectGrainTests.swift`

**Interfaces:**
- Produces:
  - `enum ObjectMaterials`: `static func hex(_ value: UInt32, _ opacity: Double = 1) -> Color` (the one literal; allowlist `"Features/Path/Objects/Forms/ObjectMaterials.swift": (1, "moment objects' physical materials, light and night")`), `static func dim(_ scheme: ColorScheme) -> Color`, `static func cast(_ scheme: ColorScheme) -> Color`.
  - `enum ObjectGrain { case paper, fibre, kraft, plastic }`; `@MainActor static func image(_ kind: ObjectGrain, seed: UInt64) -> Image?`: an alpha-only 128 px tile from `PostmarkNoise.alphas(size:seed:)`, stretched per kind (fibre and kraft: x by 4, the board's `baseFrequency='.02 .35'` / `'.9 .25'`), memoised, a failure logged once and cached as nil. Drawn tiled (`.resizable(resizingMode: .tile)`) at opacity 0.07 (paper), 0.09 (fibre), 0.5 multiply (kraft), 0.05 (plastic), the board's `--grain`, `--fibre`, `--kraft` alphas.
  - `SpineType.Face.mono` (`UIFont.monospacedSystemFont(ofSize:weight:)`, max weight 800) and four object ranks, all `scaling: .none`: `objectHand(size:)` (Caveat 600), `objectMono(size:weight:)`, `objectCaps(size:trackingEm:)` (Inclusive 600, uppercase), `objectPrint(size:italic:)` (Ysabeau 400).
  - `struct ObjectPhoto: View` — `init(path: String, ratio: CGFloat, look: Look)`, `enum Look { case colour, silver }`; draws the decoded photo cropped (`.fill`) to `ratio`, looked up in `SpineCardFace`'s order: `spineSnapSource.image`, `SnapImageCache.shared`, then its own fetch through `spineSnapSource.url`, stored in `SnapImageCache.shared` (same steps as `SpineCardFace.loadPhoto`; `SpineCardFace` is not changed). Until decoded: a `Color.pebbles.surfaceContainerHighest` bed. `silver` = `.grayscale(1).contrast(1.1).brightness(-0.03)` plus a 13 % sepia multiply from the palette. A failed fetch logs once per URL.
  - `struct ObjectPeople: View` — `init(snapshot:, context:, namedInFull: Int, markSide: CGFloat, name: SpineType.Style, ink: Color)`; `PeopleLines.peopleLine(_:order:locale:namedInFull:)` over the snapshot's soul ids, each named soul as `SoulMark` + name, the rest as "& N others" (the card's existing string); wraps.
  - `enum ObjectSpeech` — `static func label(model: LocalizedStringResource, snapshot: MomentObjectSnapshot, soulNames: [String: String], soulOrder: [String], locale: Locale, carries excerpt: Bool) -> String`: "<model>. <name, or the emotion's localized name when untitled>. <full date and time>. With <names, then & N others>. <emotion>." plus the excerpt when the model prints it.

- [ ] **Step 1: Write the failing tests.** `ObjectSpeechTests`: `labelReadsInOrder` ("Instant print. Le toit. Saturday 12 July 2026, 22:40. With Ana, Elio. Joy." in en); `untitledUsesEmotion`; `eightSoulsFold` (8 souls, `namedInFull` 3 → three names then "and 5 others"); `noSoulsOmitsWith`; `excerptOnlyWhenCarried`. `ObjectTypeTests`: `objectRanksDoNotScale` (each object rank's `scaling == .none`, and `SpineType.resolve(…, dynamicTypeSize: .accessibility5)` gives the same point size as `.large`); `monoFaceResolves` (the resolved `uiFont` is fixed-pitch: `"iiii"` and `"MMMM"` measure equal). `ObjectGrainTests`: `grainIsMemoised` (two calls return images of the same `CGImage` identity); `kindsDiffer`.
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement**; add the allowlist line and the strings (`"& %lld others"` exists; add "With %@" only if the card has none).
- [ ] **Step 4: Run `ObjectSpeechTests`, `ObjectTypeTests`, `ObjectGrainTests`, `ThemeLiteralsTests`, `SpineTypeTests`: PASS. Lint.**
- [ ] **Step 5: Commit** — `feat(ios): materials, type and parts for moment objects`

### Task 3 (part 1): The pebble forms

**Files:**
- Create in `apps/ios/Pebbles/Features/Path/Objects/Forms/`: `PebbleMarkGeometry.swift`, `PebbleInkStamp.swift`, `PebblePostmark.swift`, `LaidStone.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Objects/Debug/MomentObjectLabView.swift` (a "Forms" section)
- Test: `apps/ios/PebblesTests/Objects/PebbleMarkGeometryTests.swift`, `apps/ios/PebblesTests/References/ObjectFormsReferences.swift`

**Interfaces:**
- Produces:
  - `enum PebbleMarkRecipe { case relief, line, engraving }`, `static func of(_ polarity: ValencePolarity) -> Self` (highlight → relief, neutral → line, lowlight → engraving), the existing seal's three recipes, so the dark or luminous side reads as it does in every other stone print.
  - `enum PebbleMarkGeometry`: `static func frame(width: CGFloat, valence: Valence) -> CGSize` (height `width / PebbleOutlineGeometry.aspectRatio(for: valence.sizeGroup)`); `@MainActor static func silhouette(_ valence: Valence, in size: CGSize) -> Path?` = `WobbledBackdropShape(art: WobbleRenderer.softBackdropArt(size: valence.sizeGroup, polarity: valence.polarity))` in that rect (the outline `StoneSeal` and `StoneRingGeometry.forStone` use); `static func carve(width: CGFloat) -> CGFloat` = `0.045 × width`, floor 1.
  - `struct PebbleInkStamp: View` — `init(valence:, glyph: PebbleGlyph?, palette: StonePalette, seed: UInt32, width: CGFloat)`. One `Canvas`, ink in one `drawLayer`: relief = silhouette filled with `spot`, glyph knocked out (`.destinationOut`, stroked `carve`); line = 15 % `spot` fill, rim and glyph in `spot` at `carve`; engraving = 9 % `deep` wash, a hatch every `0.05 × width` clipped to the silhouette, glyph in `deep` over a ground halo. Then `PostmarkNoiseImage.image(seed:)` cut with `.destinationOut` (ink texture), `.blendMode(.multiply)` on the paper. The glyph is `GlyphThumbnail(strokes: glyph.strokes, side: 0.56 × min(w, h))` resolved as a `Canvas` symbol, as `DomainPostmark` does. Nil glyph: silhouette and recipe only.
  - `struct PebblePostmark: View` — `init(valence:, glyph:, palette:, seed:, emotionName: String, date: Date, diameter: CGFloat)`. Laid out at `CardLayout.postmarkDiameter` (72) and scaled by `diameter / 72` so `PostmarkRing.layout(name:diameter:locale:)` (its ring text, uppercased emotion name) is reused unchanged; outer ring, inner ring, at the centre a `PebbleInkStamp` at 0.36 × diameter, a mono date band (`dd.MM.yy`, then the time below at 0.6 × size) across the lower third between two hairlines; all in `spot`, cut by the noise; `.rotationEffect(.degrees(-8))` (a postmark is struck, not printed).
  - `struct LaidStone: View` — `init(valence:, glyph:, palette: EmotionPalette?, seed: UInt32, width: CGFloat)`: `PebbleStoneView(valence:glyph:palette:seed:)` framed by `PebbleMarkGeometry.frame`; its own painted shadows, never `SpineStone` (which owns the rings).

- [ ] **Step 1: Write the failing tests.** `PebbleMarkGeometryTests`: `recipeFollowsPolarity` (three cases); `silhouetteFit` (for every `Valence.allCases` at width 60: the path exists, its `boundingRect` lies inside the frame within 0.5 pt, and spans ≥ 85 % of the frame's width and height); `frameKeepsOutlineAspect` (`frame.width / frame.height == PebbleOutlineGeometry.aspectRatio`, accuracy 0.001); `carveFloorsAtOnePoint` (`carve(width: 10) == 1`, `carve(width: 60) == 2.7`).
- [ ] **Step 2: Run, expect failure. Step 3: Implement. Step 4: Run, PASS.**
- [ ] **Step 5: Forms references** (`ObjectFormsReferences`, both schemes, on a paper swatch drawn from `ObjectMaterials`): `stampSheet` (the three polarities × small/medium/large at 60 pt, as board l5), `markWithoutGlyph` (stamp and postmark with `glyph: nil`), `postmarkSheet` (three polarities at 80 pt), `laidStoneSheet` (three polarities at 70 pt on kraft). Add a "Forms" section to the lab showing the same sheets.
- [ ] **Step 6: Look at every PNG against board l5** (`apps/ios/build/card-exploration/l/shots/l5.html.png`) and l1 prise 1's corner stamp: does each of the four signs read at 40 pt? no ring anywhere around the laid stone? Fix and re-render until yes. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the pebble as ink stamp, postmark and laid stone`

### Task 4 (part 2): `instant`

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/Instant/InstantObject.swift`, `InstantPalette.swift`, `InstantLayout.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Objects/MomentObjects.swift` (register); `Localizable.xcstrings` ("Instant print" / "Instantané")
- Test: `apps/ios/PebblesTests/Objects/InstantObjectTests.swift`, `apps/ios/PebblesTests/Objects/ObjectReferenceFixtures.swift`, `apps/ios/PebblesTests/References/InstantObjectReferences.swift`

**Interfaces:**
- Produces: `struct InstantObject: MomentObject` — slug `instant`, needs `photo: .required, words: false, voice: false`. `enum InstantLayout`: `static func aspect(ratio: CGFloat?) -> CGFloat` = `100 / (33 + 88 / r)` with `r = ObjectSizes.clampedRatio(ratio)`. `ObjectReferenceFixtures` (shared by Tasks 4–8): snapshots built from `SpineFixtureWeek` photos primed in a `SnapAspectCache` (ratios 2:3, 1:1, 3:2), `noPhotoWords`, `noPhotoVoice`, `longest` (a 120-character title, eight souls), `emojiTitle` ("🎉🎉🎉"), `noGlyph`; `pathWidth(for:)` and `openedWidth` from `ObjectSizes` at `ReferenceConfig.phoneWidth − 2 × CardLayout.pageMargin`; `func render(_ model:, _ snapshot:, width:) -> some View` on `Color.pebbles.surface` with `SpineFixturePhotos.source`.

Composition (board l1, prise 1; units of the print's width): photo window at 6u from the left, right and top, 88u wide, height `88u / r`, filled `colour`, inner shadow 0.6u and a 0.2 vignette; bottom margin 27u holding, from 4u under the photo, the title in `objectHand(9.5u)` one line (minimum scale 0.75, then tail), the date `objectMono(4u)` ("sam. 12 juil. 2026 · 22:40", abbreviated weekday, day, month, year, time) in ink 2, then `ObjectPeople` (`namedInFull` 4, mark 4.6u, names `objectCaps(3.6u, 0.13)`); the text column stops 20u short of the trailing edge. `PebbleInkStamp` 17u wide in the trailing bottom corner, 2u from the edges. Paper: gradient `0xFBFAF6 → 0xF5F3EC → 0xF1EFE7` at 172°, `ObjectGrain.paper`, corner radius 1u, the board's top highlight and three cast shadows (`0 0.2u 0.2u`, `0 0.7u 1.3u`, `0 4.7u 7.3u −3.3u`, colour `ObjectMaterials.cast`). Inks in `InstantPalette`: title `0x1D1B16`, date `0x4A463E`, people `0x2B2822`; photo bed `0x1D1B18`. Untitled: the hand line shows the emotion's localized name. VoiceOver: one element, `ObjectSpeech.label(model: InstantObject.displayName, …, carries excerpt: false)`, trait `.isImage`.

- [ ] **Step 1: Write the failing tests.** `InstantObjectTests`: `needs` (equals the value above; `met` false without a photo); `aspectByRatio` (`aspect(1) == 100/121`, `aspect(1.5) == 100/(33+88/1.5)`, `aspect(2/3) == 100/165`, accuracy 0.0005); `aspectClampsRatio` (`aspect(4) == aspect(2)`, `aspect(0.2) == aspect(0.5)`); `pendingIsSquare` (`aspect(nil) == aspect(1)`); `resolvesWithoutPhotoToClassic` (`MomentObjects.resolve("instant", for: noPhotoWords)` is `ClassicObject`); `registered` (`MomentObjects.all` contains it).
- [ ] **Step 2: Run, expect failure. Step 3: Implement and register. Step 4: Run, PASS.**
- [ ] **Step 5: References** (`InstantObjectReferences`): `{portrait, square, landscape} × {path, opened} × {paper, night}`; `instantLongest`, `instantEmojiTitle`, `instantNoGlyph` (paper, path); `instantRTL` (paper, opened, `.rightToLeft`); `instantAx5` (paper, path, `.dynamicTypeSize(.accessibility5)`: its image size equals the `.large` one); `heldInstantRecto` / `heldInstantVerso` through `PebbleCard(model: InstantObject.self)` (paper).
- [ ] **Step 6: Look at every PNG against l1 prise 1** (`l/shots/l1.html.png`, `l1-1.html.png`): margin proportions, hand title weight, stamp size and corner, shadow depth; then at night beside the magnéto's night render. Fix, re-render, until each matches. Check in the lab at both sizes. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the instant print model`

### Task 5 (part 3): `old-print`

**Files:** Create `apps/ios/Pebbles/Features/Path/Objects/OldPrint/OldPrintObject.swift`, `OldPrintPalette.swift`, `OldPrintLayout.swift`; modify `MomentObjects.swift`, `Localizable.xcstrings` ("Old print" / "Vieux tirage"); test `PebblesTests/Objects/OldPrintObjectTests.swift`, `PebblesTests/References/OldPrintObjectReferences.swift`.

**Interfaces:**
- Produces: `struct OldPrintObject: MomentObject` — slug `old-print`, needs `photo: .required`. `enum OldPrintLayout`: `static func aspect(ratio:) -> CGFloat` = `100 / (26.1 + 90.6 / r)`; `static func edge(date: Date, locale: Locale, calendar: Calendar) -> (leading: String, centre: String, trailing: String)` = ("▸ d", "dd.MM.yyyy · HH:mm" in the locale's hour cycle, "dA"), d the day of the month.

Composition (board g6): white border 3.2u (`0xF4F1EA` paper with `ObjectGrain.paper`), black frame `0x141210` 1.5u on three sides and 4.4u at the foot, the photo inside it `silver`, corners 0.7u; the frame's foot carries `edge` in `objectMono(2.4u)` `0xD8D0C2` at 0.85; margin 17u below: title `objectMono(3.2u, 600)` `0x1F1D18` up to 2 lines, `ObjectPeople` (`namedInFull` 4, mark 3.2u, `objectCaps(2.6u, 0.13)`), the emotion `objectMono(2.8u)` `0x6A645A` prefixed "· "; `PebbleInkStamp` 13u wide at the margin's trailing side, centred on it. Shadows: the instant's three, a hair shallower (the board's `.op`).

- [ ] **Step 1: Failing tests:** `needs`; `aspectByRatio` (`aspect(1) == 100/116.7`, `aspect(1.5) == 100/86.5`, `aspect(2/3) == 100/162`, accuracy 0.0005); `aspectClampsRatio`; `edgeTexts` (3 Aug 2026 19:05 in fr: `("▸ 3", "03.08.2026 · 19:05", "3A")`; in en-US the centre uses the 12-hour cycle); `registered`.
- [ ] **Step 2–4: fail, implement, pass.**
- [ ] **Step 5: References:** the three ratios × path/opened × both schemes; `oldPrintLongest`, `oldPrintRTL`; held recto/verso.
- [ ] **Step 6: Look at every PNG against g6** (`g/shots/g6.png`): frame thickness at the foot, edge text legibility at Path size, silver tone (not blue, not brown). Fix until it matches. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the old print model`

### Task 6 (part 4): `tag`

**Files:** Create `apps/ios/Pebbles/Features/Path/Objects/Tag/TagObject.swift`, `TagPalette.swift`, `TagAssembly.swift`, `TagString.swift`; modify `MomentObjects.swift`, `Localizable.xcstrings` ("Tag" / "Étiquette"); test `PebblesTests/Objects/TagAssemblyTests.swift`, `PebblesTests/References/TagObjectReferences.swift`.

**Interfaces:**
- Produces: `struct TagObject: MomentObject` — slug `tag`, needs `photo: .either`. `enum TagAssembly`: `static func layout(ratio: CGFloat?) -> Layout` with `struct Layout { let size: CGSize; let print: CGRect?; let tag: CGRect; let loop: Bool }` in units of the object's width (`size.width == 100`). Without photo: tag `(0, 22, 100, 157)`, loop true (the string's loop rises 22u above the tag), `size.height == 179`. With photo: the photo fits a 71u × 66u box at ratio r (clamped), the print (photo + 2.4u white border) at `(6, 6)`; the tag 52u wide (height 52 × 1.57) at `x = 43`, `y = max(print.maxY − 16, 30)`; `size.height = tag.maxY`. `static func aspect(ratio:hasPhoto:) -> CGFloat = 100 / size.height`.

Composition (board f2; tag units `t = tag.width / 100`): kraft card `0xEFE4CB → 0xE2D2B0` at 174°, `ObjectGrain.fibre` and `.kraft` multiplied at 0.55, shoulders cut at 25 % / 75 % of the width down to 11 % of the height; a reinforcing ring 17t across and a metal eyelet 9t (`0xE9E0CF`, `0x6F695E`, `0xC9C5BC`, `0xF1EFE9`, `0xA19C92`) centred 10t from the top; `LaidStone` 44t wide at 20t; text from 68t, 8.5t left / 7.4t right: the date stamp (a two-cell box, `objectMono(4.9t, 700)`, "8 OCT. 2026 | 21:00", berry ink `0x8E4955` at 0.85 multiply, rotated −2.2°, cut by the noise), the title `objectHand(13t)` up to 3 lines then tail, `ObjectPeople` (`namedInFull` 3, mark 6t, `objectCaps(4.8t, 0.13)`), the excerpt `objectPrint(6.8t, italic)` `0x3D372F` up to 2 lines, the emotion `objectCaps(4.8t, 0.3)` berry at the foot, centred. String (`TagString`, a `Shape`): stroke 1.5t `0xC9B48C` under a dashed twist `0x9C8762` (dash 0.7t/1.3t). Without photo it leaves the eyelet in a knotted loop; with photo it passes twice round the print at 40 % of its height (ends tucked behind the print's edges: drawn under the print where they turn), knots on the print's face and runs to the eyelet. The standalone tag is straight; in the assembly the print sits at −1.5° and the tag at +4°, inside straight bounds. The photo appears once, in the print.

- [ ] **Step 1: Failing tests (`TagAssemblyTests`):** `noPhotoLayout` (size `100 × 179`, loop true, print nil); `landscapeLayout` (r 1.5: print `(6, 6, 75.8, 52.1)` ±0.05, tag.y `42.13`, size.height `123.77`); `portraitLayout` (r 2/3: photo 44 × 66, tag.y `60.8`); `tagInsideBounds` (for r in 0.5…2 step 0.1: tag and print within `size`); `stringFastens` (`TagString` endpoints: both turns start and end outside the print's horizontal edges); `aspectClampsRatio`; `needs` and `registered`.
- [ ] **Step 2–4: fail, implement, pass.**
- [ ] **Step 5: References:** no photo, portrait, square, landscape × path/opened × both schemes; `tagLongest` (eight souls, 120-character title, a 160-character excerpt); `tagRTL`; held recto/verso with photo.
- [ ] **Step 6: Look at every PNG against f2** (`f/shots/f2.png`) and the l5 "pierre sur kraft" tile: the string must read as knotted and wrapped round the print, never lying on top; the stone has no rings and its own shadow; kraft is not flat. Fix until it matches. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the tag model`

### Task 7 (part 5): `telegram`

**Files:** Create `apps/ios/Pebbles/Features/Path/Objects/Telegram/TelegramObject.swift`, `TelegramPalette.swift`, `TelegramStrips.swift`; modify `MomentObjects.swift`, `Localizable.xcstrings` ("Telegram" / "Télégramme", "Words" / "Mots", "Filed on" / "Déposé le", "At" / "À", "To" / "Destinataire"); test `PebblesTests/Objects/TelegramStripsTests.swift`, `PebblesTests/References/TelegramObjectReferences.swift`.

**Interfaces:**
- Produces: `struct TelegramObject: MomentObject` — slug `telegram`, needs `photo: .forbidden, words: true, voice: false`; `aspect` constant `1.36` (the form does not grow with the message). `enum TelegramStrips`: `static func message(name: String?, excerpt: String?, locale: Locale) -> String` (name, then " STOP ", then the excerpt; every run of `.`, `!`, `?`, `…` becomes " STOP"; uppercased with `locale`; whitespace collapsed; empty when both are empty); `static func lines(_ message: String, widths: [CGFloat], measure: (String) -> CGFloat) -> [String]` (greedy on words, one line per entry of `widths`; a word wider than its line is broken between grapheme clusters; when the message does not fit, the last line ends with "…" and still fits); `static func wordCount(_ excerpt: String?) -> Int` (whitespace-separated words of the excerpt).

Composition (board h7 "sans photo", k2; units of the form's width): paper `0xF3EEE0 → 0xEAE3D0` at 170° with `ObjectGrain.fibre`, an inner rule 1.8u in (0.25u, `0x3F5569` at 0.7); header "TÉLÉGRAMME" / "TELEGRAM" `objectCaps(5u, 0.3)` in `0x3F5569` over a 0.5u rule (no office name: the board's "Postes et télégraphes" is a brand-like line and is dropped); a grid of three cells (no place, so no "Origine"): Words (`wordCount`), Filed on (`dd.MM.yy`), At (time), labels `objectCaps(1.8u, 0.2)` `0x4F6274`, values `objectMono(3u, 600)`; the "To" row with `ObjectPeople` (`namedInFull` 3, mark 3u, `objectCaps(3.1u, 0.12)`) or "—"; then up to four strips, each a pasted paper tape (`0xFBF8EF → 0xF4F0E4`, hairline and 0.2u shadow) holding one line `objectCaps(3u, 0.08)` `0x1D1B16`, `widths` = `[84u, 84u, 58u, 58u]` minus 3.6u tape padding (lines 3–4 leave room for the postmark); `PebblePostmark` 24u across, its centre 15u from the trailing and bottom edges. `measure` in the view is `UIFont` width of the `objectCaps` rank at the strip size. VoiceOver carries the excerpt.

- [ ] **Step 1: Failing tests (`TelegramStripsTests`, with `measure = { CGFloat($0.count) }`):** `stopsReplacePunctuation` (`message(name: "Il a dit oui", excerpt: "Rendez-vous dimanche. Ça stop!", fr)` == "IL A DIT OUI STOP RENDEZ-VOUS DIMANCHE STOP ÇA STOP STOP"); `frenchUppercase` ("é" → "É", "ç" → "Ç"); `nameOnly` and `excerptOnly`; `emptyGivesNoLines`; `atMostFourLines` (a 300-character message, widths `[20, 20, 14, 14]`: 4 lines, each `count ≤` its width, the last ends "…"); `longWordBreaks` (160 characters with no space: every line full, nothing lost before the ellipsis); `emojiNeverSplits` (a run of family emoji: every line is whole grapheme clusters); `wordCountCountsExcerpt` ("Il a dit oui. Rendez-vous" → 5); `needs` (no photo + no words → not met; photo → not met); `registered`.
- [ ] **Step 2–4: fail, implement, pass.**
- [ ] **Step 5: References:** one-line, two-line and four-line messages, a name with no excerpt, × path/opened × both schemes; `telegramOverflow` (160-character excerpt and a 120-character title); `telegramRTL`; held recto/verso.
- [ ] **Step 6: Look at every PNG against h7 and k2** (`h/shots/h7.html.png`, `k/shots/k2-0.html.png`): strips read as pasted tapes, the postmark is struck in the pebble's colour with all four signs, nothing collides at four lines. Fix until it matches. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the telegram model`

### Task 8 (part 6): `cassette`

**Files:** Create `apps/ios/Pebbles/Features/Path/Objects/Cassette/CassetteObject.swift`, `CassettePalette.swift`, `CassetteShell.swift`; modify `MomentObjects.swift`, `Localizable.xcstrings` ("Cassette" / "Cassette"); test `PebblesTests/Objects/CassetteObjectTests.swift`, `PebblesTests/References/CassetteObjectReferences.swift`.

**Interfaces:**
- Produces: `struct CassetteObject: MomentObject` — slug `cassette`, needs `photo: .forbidden, words: false, voice: true`; `aspect` constant `1.58` (a compact cassette, 100 × 63.3u). `CassetteShell: Shape` (the body with its 3u corners and the foot's trapezoid, 60u at the base, 46u at the top, 13u tall).

Composition (boards i5 "sans photo", k3; units of the body's width): cream moulded plastic, the magnéto's ramp copied into `CassettePalette` (`0xFBF6EC → 0xF2EADC → 0xE6DBC8`, edge `0xCDBFA8`, shade `0x7A603C` at 0.22) with `ObjectGrain.plastic`, four screws (2u, cross-slotted) 2.5u from the corners, the foot's two capstan holes and two guide holes `0x2A2420`; the label inset 6u at the sides and 4u at the top, 44u tall, paper `0xFBFAF6` with `ObjectGrain.paper`: "A" `objectCaps(6u, 0)` 700, the title `objectHand(7.5u)` on a hairline, one line (scale 0.75 then tail), the date `objectMono(3.2u)` right-aligned under it; the label's mark `PebbleInkStamp` 10u at the leading side with the emotion `objectCaps(2.4u, 0.18)` under it; the window 38u × 13u, smoked glass (the magnéto's glass ramp), two reels 9u (hub in the pebble's `spot`); the band 9u tall across the label's foot in the pebble palette's `shaded`, `ObjectPeople` (`namedInFull` 3, mark 3u, `objectCaps(2.6u, 0.13)`) in `Color.pebbles.onPrimary`. No duration: the summary carries none and this stack changes no data; the window centres in the space the board gave to the duration.

- [ ] **Step 1: Failing tests:** `needs` (voice without photo met; voice with photo not met; no voice not met); `aspectIsConstant` (`aspect(for:)` == 1.58 for every fixture); `resolvesWithPhotoToClassic`; `registered`.
- [ ] **Step 2–4: fail, implement, pass.**
- [ ] **Step 5: References:** `noPhotoVoice` with zero, three and eight souls × path/opened × both schemes; `cassetteLongest`; `cassetteRTL`; held recto/verso.
- [ ] **Step 6: Look at every PNG against i5 and k3** (`i/shots/i5.png`, `k/shots/k3-0.html.png`) and beside the magnéto reference (`VoiceMachineReferences`): the shell must not read flat under the label (the board's stated weakness), the plastic matches the magnéto's. Fix until it matches. Lint.
- [ ] **Step 7: Commit** — `feat(ios): the cassette model`

### Task 9: Submit the stack

- [ ] **Step 1:** `gh stack init` with the six branch names in order; commits placed on their own branch as each part is built (never patch a lower part from a higher branch: `gh stack down`, commit, `gh stack rebase --upstack`).
- [ ] **Step 2:** `gh stack submit --auto`, then `gh pr edit` each PR: title from the table, body `Part of #1751` (the top PR `Resolves #1751`), key files, the board each model was judged against, `Data safety: no change`; labels and milestone from the issue after the maintainer confirms. No Kritik finding ids.
- [ ] **Step 3:** References: add `rebaseline-ios-screenshots` to part 1's PR alone, wait for the bot's commit, look at the committed PNGs, then the next part (retarget per the gh-stack rebaseline note before merging a parent).
- [ ] **Step 4:** Arkaik: through the `arkaik-mcp` tools, move the moment-objects acceptance to `development` and add the five models to its view node's notes; if the tools are unavailable, say so and stop. Drop the build-journal pebble (`--collection iOS`, `--size medium`, `--valence highlight`, a lab screenshot).
- [ ] **Step 5:** Device pass in the lab on the maintainer's iPhone, model by model against its board, paper and night; merge is the maintainer's (`gh stack merge --yes --squash` on an explicit go).
