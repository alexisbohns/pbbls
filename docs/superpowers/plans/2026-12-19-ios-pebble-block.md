# iOS opened page: no verso, a pebble block — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The opened moment page loses its verso and its turn. The date moves into a two-button Liquid Glass header. The page under the object reads: sharing, note, voice, collections, then a moulded-pulp **pebble block** that shows the pebble (stone, emotion, domains, polarity, intensity). On a bare moment the same block shows empty and asks to be filled.

**Architecture:** Pure logic first, in `Features/Path/Card/Logic/`: what each cell says (`PebbleBlockContent`, `PebbleBlockWords`), which figure gets ink (`BlockFigures`), the emotion ink and its contrast check (`BlockInk`, `PulpPalette`), the seal outline (`WaxSealGeometry`), the box metrics (`PebbleBlockLayout`) and the page order (`PageBlocks`). Views sit in a new `Features/Path/Card/Block/` folder, one view per cell, so a cell can become tappable later without touching the others. The seals are rendered once per domain and size into a cached image. The pulp reuses the objects' fibre grain tile. The stack adds the block *before* it removes the verso, so no merged part ever hides a pebble's emotion, domains or collections.

**Tech Stack:** SwiftUI (iOS 17), `@Observable`, Swift Testing, `ReferenceImage` renders (on demand, `ios-renders.yml`), `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-19-ios-pebble-block-design.md` (approved; every decision in it is final). Board `boite2/` in the hosted hub « Le bloc galet » is the visual target (private to the maintainer; the spec carries its metrics).

## Parts of this stack (bottom to top)

| Part | Branch | PR title |
|---|---|---|
| 1 | `feat/NNNN-pebble-block-ios-1-polarity-words` | `feat(ios): polarity reads positive, neutral, negative` |
| 2 | `feat/NNNN-pebble-block-ios-2-filled-block` | `feat(ios): the pebble block on a pebble's page` |
| 3 | `feat/NNNN-pebble-block-ios-3-empty-block` | `feat(ios): the empty pebble block on a bare moment` |
| 4 | `feat/NNNN-pebble-block-ios-4-no-verso` | `feat(ios): the opened card no longer turns` |
| 5 | `feat/NNNN-pebble-block-ios-5-header-page-order` | `feat(ios): the date in the header, the page in its new order` |

**Why this order and not the one first sketched (header, then removal, then the block).** Today the verso is the only place a pebble's emotion, stone, domains and collections appear on its page (`CardVerso`). If the removal landed before the block, two mergeable parts would show a pebble with none of them. Moving the date into the header first is also awkward: today the date shares its row with the turn control (`MomentPageBlocks.dateRow`, `FooterLayout`), so part 2 of that order would ship a row holding only a turn. So the block and the collections line come first (parts 2–3), sitting under today's blocks. Then the verso goes (4), and the header and the final order come last (5). The dark pulp is not a part of its own: it ships with the block in part 2. A part that leaves the block unreadable in dark mode would not stand on its own, and the spec asks for the dark proposal in the block's first part.

Ask the maintainer for the issue number (replaces `NNNN`), labels and milestone before the first PR. Every PR body: `Resolves #NNNN` on the top part only (`Part of #NNNN` below it), key files, `Data safety: no change`.

## Global Constraints

- iOS 17 APIs; `@Observable`, never `ObservableObject`; Swift Testing (`@Suite`, `@Test`, `#expect`), never XCTest; `os.Logger` on failure paths, never `print`.
- Colours through `Color.pebbles.<role>`. A material's literal goes through `ObjectMaterials.hex(0xRRGGBB)`, as `TagPalette` does, so `ThemeLiteralsTests` gains no allowlist entry. Type through `.spineType(...)` styles, each new style pinned in `SpineTypeTests.rows`.
- User-facing strings in `Localizable.xcstrings` with `en` and `fr`, none `New` or `Stale`. French says « galet », never « caillou » (`CardStringsTests.galet`).
- No schema, RPC or stored-value change. `lowlight`/`neutral`/`highlight` stay as raw values and as `ValencePolarity` case names. iOS only: no web and no Android change.
- **No red.** The emotion ink is the emotion's own colour. Errors stay orange (`Color.pebbles.error`).
- **Weight:** nothing animates at rest. No per-frame Core Image filter. Seals render once per (domain, side, scale) and are cached. The pulp grain is `ObjectGrain.fibre`'s existing tile, and no new texture is made.
- One grammar in every cell: the label in small caps at the top leading corner, the value under it in Ysabeau italic, lowercase. Values are 13 pt (domain names 11 pt) and must reach ≥ 4.5:1 on the pulp.
- Box metrics (spec, from the mock): two equal columns, 7 pt gaps, top rows 86 pt each (the stone cell spans both), bottom band 64 pt, seal hollows 37 pt holding 33 pt seals, polarity curves 30 × 19 stacked 13 pt apart (positive on top), burnt-sienna wax.
- Three domains at most. A payload carrying more shows its first three.
- Delete only code with no caller left (`grep -rn` across `Pebbles` and `PebblesTests` before each deletion). A test is not a caller: delete the tests of deleted code along with it. Do not refactor anything this plan does not name. If something is worth improving, mention it in the PR instead.
- Tests: from `apps/ios`, on this worktree's own simulator (create `iPhone 17 block` if absent; never the shared "iPhone 17"), with `-derivedDataPath build/dd-block`. Command: `xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=iPhone 17 block' -derivedDataPath build/dd-block -only-testing:PebblesTests/<Suite>`. After `xcodegen generate`, delete `build/dd-block/Build` before trusting a build. Lint: `npm run lint --workspace=@pbbls/ios`.
- Renders: `TEST_RUNNER_PBBLS_RECORD_REFERENCES=1` with the command above and `-only-testing:PebblesTests/References/<Suite>`. PNGs land in the git-ignored `build/references/`. Never commit a render. CI renders on demand through `ios-renders.yml` (`suites` input). There is no pixel gate and no rebaseline label.
- Commits: `feat(ios): …` / `test(ios): …` / `docs: …`, lowercase, one logical change each, ending with the session's Co-Authored-By line.

## Review Focus

1. **A seeded open.** The Path's press opens the page from the seed before the moment loads, and the seed has `domains: []` (`MomentDetail+Seed.swift`). The domains cell must draw three blind hollows with no question, then the seals and names fade in when the detail lands, and the box must not grow by a line when they arrive. Pinned by `seededPebbleHasNoQuestions` (Task 2.1) and `seededBlockKeepsItsHeight` (Task 2.5).
2. **Long domain names at large Dynamic Type** (« développement personnel », « santé mentale », three of them under 33 pt seals). The names wrap centred under each seal and are never truncated. The box grows in height. Figures and seals keep their size. Pinned by `longDomainNames` and `largestType` (Task 2.5).
3. **No palette, or a bad one.** The palette service has not loaded, the emotion is unknown (`palette == nil`), or a hex is malformed. The emotion ink falls back to the pulp's plain ink, nothing crashes, and every value still reaches 4.5:1. Pinned by `nilPaletteInksPlain` and `malformedHexInksPlain` (Task 2.2).
4. **A card saved before the update.** `@SceneStorage("heldCard")` holds `{"momentId":…,"face":"verso"}` from today's build. After part 4 it must restore the page at rest, ignoring the face. Pinned by `legacyFaceIsIgnored` (Task 4.1).
5. **The header at accessibility sizes** with a long French date (« Mer. 30 sept. 2026 · 20:30 »). The date never runs under the two buttons. It wraps to two centred lines, and the buttons keep their 44 pt. Pinned by `headerLargestType` (Task 5.3).

---

## Part 1 — Polarity words

### Task 1.1: Rename the polarity across iOS

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Models/Valence.swift` (`label`, `headlineWord`, `shortLabel`, `ValencePolarity.axisLabel`)
- Modify: `apps/ios/Pebbles/Features/Path/Valence/ValenceHelpSheet.swift` (the "Left to right" line)
- Modify: `apps/ios/Pebbles/Features/Achievements/Copy/AchievementsCopy+Sheets.swift` (`kind`)
- Modify: `apps/ios/Pebbles/Resources/Localizable.xcstrings`
- Modify: `docs/decisions/log.md` (append one entry)
- Test: `apps/ios/PebblesTests/ValenceMetadataTests.swift`, `apps/ios/PebblesTests/Card/ValenceLockupTests.swift`, `apps/ios/PebblesTests/Achievements/AchievementsSheetRowsTests.swift`, new `apps/ios/PebblesTests/PolarityWordsTests.swift`

**Interfaces:**
- Produces: the literal keys `"Positive"`, `"Negative"`, `"Positive — small|medium|large"`, `"Negative — small|medium|large"`, `"Left to right: negative, neutral, positive."`. `"Neutral"` and its rows are unchanged. The old keys `"Highlight"`, `"Lowlight"`, `"Highlight — …"`, `"Lowlight — …"` and the old "Left to right" key are removed from the catalog. `"Highlights"` (the photo filter) is not a polarity and stays.

| key | en | fr |
|---|---|---|
| `Positive` | Positive | Positif |
| `Negative` | Negative | Négatif |
| `Positive — small` / `medium` / `large` | Positive — small / medium / large | Positif · petit / moyen / grand |
| `Negative — small` / `medium` / `large` | Negative — small / medium / large | Négatif · petit / moyen / grand |
| `Left to right: negative, neutral, positive.` | (same) | De gauche à droite : négatif, neutre, positif. |
| `achievements.ceremony.six_firsts.body` (value only) | Small, medium and large; negative, neutral and positive. | Petit, moyen et grand ; négatif, neutre et positif. |

- [ ] **Step 1: Write the failing test** `PolarityWordsTests.swift`:

```swift
@Suite("Polarity words") struct PolarityWordsTests {
    private func fr(_ r: LocalizedStringResource) -> String { var c = r; c.locale = Locale(identifier: "fr"); return String(localized: c) }
    private func en(_ r: LocalizedStringResource) -> String { var c = r; c.locale = Locale(identifier: "en"); return String(localized: c) }
    @Test func axisLabels() {
        #expect(ValencePolarity.allCases.map { en($0.axisLabel) } == ["Negative", "Neutral", "Positive"])
        #expect(ValencePolarity.allCases.map { fr($0.axisLabel) } == ["Négatif", "Neutre", "Positif"])
    }
    @Test func headlineWord() {
        #expect(fr(Valence.highlightLarge.headline.word) == "Positif")
        #expect(fr(Valence.lowlightSmall.headline.word) == "Négatif")
    }
    @Test func optionLabels() { #expect(fr(Valence.lowlightMedium.label) == "Négatif · moyen") }
    @Test func noOldWordLeft() {
        // Every value of every catalog entry, both languages, minus the photo filter's "Highlights".
        let words = ["Temps fort", "Creux", "Highlight", "Lowlight", "temps fort", "creux", "highlight", "lowlight"]
        #expect(CatalogValues.all(excludingKeys: ["Highlights"]).allSatisfy { v in !words.contains { v.contains($0) } })
    }
}
```

`CatalogValues.all(excludingKeys:)` is a test helper in the same file. It decodes `Localizable.xcstrings` from the test bundle's host app (as `LocalizationTests` reads it; follow that file) into every `en`/`fr` value.

- [ ] **Step 2: Run, expect FAIL** (`-only-testing:PebblesTests/PolarityWordsTests`).
- [ ] **Step 3: Change the Swift literals** to the new keys, edit the catalog entries (insert as text at the right alphabetical anchor, never rewrite the whole file; remove the old keys), and update the three existing suites' expected words (`"Highlight"` → `"Positive"`, `"Lowlight"` → `"Negative"`).
- [ ] **Step 4: Run** `PolarityWordsTests`, `ValenceMetadataTests`, `ValenceLockupTests`, `AchievementsSheetRowsTests`, `LocalizationTests`, `CardStringsTests`, and expect PASS. Then lint. Open the catalog in Xcode: nothing `New` or `Stale`.
- [ ] **Step 5: Append the decision-log entry** `## 2026-12-19 — Polarity is named positive, neutral, negative (iOS first)`. It says: the stored values stay `lowlight/neutral/highlight`; web and Android rename in their own issues; the stones' material names (gem, river pebble, lava stone; `path.spine.stone.*`) are not polarity words and stay.
- [ ] **Step 6: Commit** `feat(ios): polarity reads positive, neutral, negative`.

---

## Part 2 — The filled pebble block

### Task 2.1: What each cell says

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/PebbleBlockContent.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/PebbleBlockWords.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/BlockFigures.swift`
- Modify: `Localizable.xcstrings`
- Test: `apps/ios/PebblesTests/Card/PebbleBlockContentTests.swift`

**Interfaces:**
- Produces:
  - `enum PebbleBlockCell: CaseIterable { case stone, emotion, domains, polarity, intensity }` (reading order).
  - `struct PebbleBlockContent: Equatable { let valence: Valence?; let emotion: EmotionRef?; let domains: [DomainRef]; static let maxDomains = 3; var isEmpty: Bool { valence == nil }; var polarity: ValencePolarity?; var intensity: ValenceSizeGroup?; static func of(_ pebble: MomentDetail.Pebble?) -> PebbleBlockContent; static let empty: PebbleBlockContent }`. `of(nil) == .empty`. `domains` is `pebble.domains.prefix(3)`.
  - `enum PebbleBlockWords`: `static func label(_ cell: PebbleBlockCell) -> LocalizedStringResource?` (nil for `.stone`); `static func value(_ cell: PebbleBlockCell, _ content: PebbleBlockContent, locale: Locale) -> String?` (lowercased with `locale`; nil when the cell prints no value: the filled stone, and a pebble's domains cell, whose names sit under the seals); `static func domainName(_ ref: DomainRef, locale: Locale) -> String` (`ref.localizedName` lowercased); `static func accessibilityLabel(_ cell: PebbleBlockCell, _ content: PebbleBlockContent, locale: Locale) -> String` ("label, value", with the domain names joined by the locale's list format; a filled stone reads `SpineCopy.stoneKind(valence, locale:)`, the empty one « Une pierre »; a pebble with no domains yet reads the label alone).
  - `enum BlockFigures { static let polarityStack: [ValencePolarity] = [.highlight, .neutral, .lowlight]; static let intensityRow: [ValenceSizeGroup] = [.small, .medium, .large]; static func inks<T: Equatable>(_ figure: T, chosen: T?) -> Bool }`.
- Strings (keys `pebble.block.*`):

| key | en | fr |
|---|---|---|
| `label.emotion` / `.domains` / `.polarity` / `.intensity` | Emotion / Domains / Polarity / Intensity | Émotion / Domaines / Polarité / Intensité |
| `polarity.highlight` / `.neutral` / `.lowlight` | positive / neutral / negative | positif / neutre / négatif |
| `intensity.small` / `.medium` / `.large` | of the day / of the week / of the month | du jour / de la semaine / du mois |
| `ask.emotion` / `.domains` / `.polarity` / `.intensity` | which one? / which ones? / which way? / from when? | laquelle ? / lesquels ? / quel sens ? / de quand ? |
| `ask.stone` | A stone | Une pierre |

- [ ] **Step 1: Write the failing tests:**

```swift
@Suite("Pebble block content") struct PebbleBlockContentTests {
    let fr = Locale(identifier: "fr_FR")
    @Test func filledWords() {
        let c = PebbleBlockContent.of(HeldCardFixtures.fullPage.pebble)       // positiveness 1, intensity 2
        #expect(PebbleBlockWords.value(.polarity, c, locale: fr) == "positif")
        #expect(PebbleBlockWords.value(.intensity, c, locale: fr) == "de la semaine")
        #expect(PebbleBlockWords.value(.emotion, c, locale: fr) == c.emotion?.localizedName.lowercased(with: fr))
        #expect(PebbleBlockWords.value(.stone, c, locale: fr) == nil)
    }
    @Test func intensityKeepsDayWeekMonth() {
        #expect(ValenceSizeGroup.allCases.map { PebbleBlockWords.value(.intensity, .of(pebble(.neutral, $0)), locale: fr) }
            == ["du jour", "de la semaine", "du mois"])
    }
    @Test func emptyAsks() {
        #expect(PebbleBlockCell.allCases.map { PebbleBlockWords.value($0, .empty, locale: fr) }
            == ["une pierre", "laquelle ?", "lesquels ?", "quel sens ?", "de quand ?"])
    }
    @Test func threeDomainsAtMost() { #expect(PebbleBlockContent.of(pebble(domains: 5)).domains.count == 3) }
    @Test func seededPebbleHasNoQuestions() {
        let seeded = PebbleBlockContent.of(pebble(domains: 0))
        #expect(PebbleBlockWords.value(.domains, seeded, locale: fr) == nil)
        #expect(PebbleBlockWords.accessibilityLabel(.domains, seeded, locale: fr) == "Domaines")
    }
    @Test func cellReadsLabelThenValue() {
        #expect(PebbleBlockWords.accessibilityLabel(.polarity, .of(pebble(.highlight, .small)), locale: fr) == "Polarité, positif")
    }
    @Test func figures() {
        #expect(BlockFigures.polarityStack.first == .highlight)
        #expect(BlockFigures.polarityStack.filter { BlockFigures.inks($0, chosen: .neutral) } == [.neutral])
        #expect(!BlockFigures.intensityRow.contains { BlockFigures.inks($0, chosen: nil) })
    }
}
```

`pebble(_:_:domains:)` is a private fixture builder through `MomentDetail.Pebble`'s memberwise init in `MomentDetail+Seed.swift`. Note that `emptyAsks` expects « une pierre » lowercased; the view draws `ask.stone` as authored (« Une pierre »), so `value(.stone, .empty)` returns it lowercased like every value, and the stone cell, which prints no label, uses `PebbleBlockWords.stoneQuestion` (the resource as authored). Add `static let stoneQuestion: LocalizedStringResource`.

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement** the three files and the strings.
- [ ] **Step 4: Run, expect PASS; lint.**
- [ ] **Step 5: Commit** `feat(ios): what the pebble block's cells say`.

### Task 2.2: The pulp, the ink and its contrast

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/BlockInk.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/PulpPalette.swift`
- Test: `apps/ios/PebblesTests/Card/BlockInkTests.swift`

**Interfaces:**
- Consumes: `CassetteLayout.luminance(red:green:blue:)` and `CassetteLayout.contrast(_:_:)` (reuse them, do not move them); `EmotionPalette.shadedHex` / `.secondaryHex`; `ObjectMaterials.hex(_:_:)`.
- Produces:
  - `struct BlockRGB: Equatable { let red, green, blue: Double; init(_ value: UInt32); init?(hex: String) /* "#RRGGBB" or "#RRGGBBAA" */; var luminance: Double; func mixed(toward other: BlockRGB, _ k: Double) -> BlockRGB; var color: Color }`.
  - `struct PulpPalette: Equatable { let face, hollow, lip, shade, ink, muted: UInt32; static let light: PulpPalette; static let dark: PulpPalette; static func of(_ scheme: ColorScheme) -> PulpPalette; var grounds: [BlockRGB] /* face, hollow */ }`. This is the proposal for the maintainer to validate on the render. Light: face `0xDED6C6`, hollow `0xD3CBBB`, lip `0xE9E3D6`, shade `0xB9B09E`, ink `0x3B342B`, muted `0x5A5247`. Dark (darker, cooler, same hollows): face `0x34363A`, hollow `0x2C2D2F`, lip `0x3F4146`, shade `0x1F2022`, ink `0xE6E1D8`, muted `0xB5B0A7`.
  - `enum BlockInk { static let minimumContrast = 4.5; static func contrast(_ ink: BlockRGB, on pulp: PulpPalette) -> Double /* the worst over grounds */; static func emotion(_ palette: EmotionPalette?, scheme: ColorScheme) -> BlockRGB }`. Algorithm (the spec leaves it to the builder): in light, start from `shadedHex`; in dark, start from `secondaryHex`. While `contrast < 4.5`, mix 8 % toward black (light) or white (dark), at most 12 steps. A nil palette or an unparsable hex returns `pulp.ink`. `dark_color` is not used: in the seed it is near-black (joy `#201202`), which reads as plain ink, not as the emotion.

- [ ] **Step 1: Write the failing tests.** The seven seeded categories' `shaded`/`secondary` hex values are copied from `packages/supabase/supabase/migrations/20260912120000_seed_emotion_reference_data.sql` into a test table.

```swift
@Suite("Block ink") struct BlockInkTests {
    @Test(arguments: Seed.categories, [ColorScheme.light, .dark])
    func everyEmotionReads(category: Seed.Category, scheme: ColorScheme) {
        let pulp = PulpPalette.of(scheme)
        #expect(BlockInk.contrast(BlockInk.emotion(category.palette, scheme: scheme), on: pulp) >= 4.5)
    }
    @Test func joyKeepsItsShade() { #expect(BlockInk.emotion(Seed.joy.palette, scheme: .light) == BlockRGB(0x714006)) }
    @Test func shameIsDarkened() {           // shaded #5E5E5E is 4.0:1 on the hollow
        #expect(BlockInk.emotion(Seed.shame.palette, scheme: .light) != BlockRGB(0x5E5E5E))
    }
    @Test func angerIsLightenedAtNight() { #expect(BlockInk.emotion(Seed.anger.palette, scheme: .dark) != BlockRGB(0xC17575)) }
    @Test func nilPaletteInksPlain() { #expect(BlockInk.emotion(nil, scheme: .light) == BlockRGB(PulpPalette.light.ink)) }
    @Test func malformedHexInksPlain() { #expect(BlockInk.emotion(Seed.broken, scheme: .dark) == BlockRGB(PulpPalette.dark.ink)) }
    @Test(arguments: [ColorScheme.light, .dark])
    func plainAndMutedInkRead(scheme: ColorScheme) {
        let pulp = PulpPalette.of(scheme)
        #expect(BlockInk.contrast(BlockRGB(pulp.ink), on: pulp) >= 4.5)
        #expect(BlockInk.contrast(BlockRGB(pulp.muted), on: pulp) >= 4.5)  // the empty block's questions are values too
    }
    @Test func eightDigitHex() { #expect(BlockRGB(hex: "#714006FF") == BlockRGB(0x714006)) }
}
```

`Seed.broken` is an `EmotionPalette` whose `shadedHex`/`secondaryHex` will not parse. If `EmotionPalette.init?` rejects such a palette outright, build `broken` from valid colours and assert on `BlockRGB(hex: "#XYZ") == nil` instead. The fallback path is the same.

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.** If `muted` falls short, darken it (light) or lighten it (dark) until the test passes. Record the final values in the file's doc comment.
- [ ] **Step 4: Run, expect PASS; lint (`ThemeLiteralsTests` included).**
- [ ] **Step 5: Commit** `feat(ios): the pulp's palette and the emotion's ink`.

### Task 2.3: Box metrics and the wax seal

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/PebbleBlockLayout.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/WaxSealGeometry.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Block/WaxSeal.swift` (the art view and `WaxSealImage`, the cache)
- Modify: `apps/ios/Pebbles/Features/Path/Card/VersoStone.swift` (an optional size)
- Test: `apps/ios/PebblesTests/Card/PebbleBlockLayoutTests.swift`, `apps/ios/PebblesTests/Card/WaxSealTests.swift`

**Interfaces:**
- Produces:
  - `enum PebbleBlockLayout { static let gap: CGFloat = 7; static let rowHeight: CGFloat = 86; static let bandHeight: CGFloat = 64; static let cellPadding: CGFloat = 10; static let hollowRadius: CGFloat = 6; static let sealHollow: CGFloat = 37; static let seal: CGFloat = 33; static let curve = CGSize(width: 30, height: 19); static let curvePitch: CGFloat = 13; static let figureBox = CGSize(width: 22, height: 22); static let figureGap: CGFloat = 6; static func boxWidth(available: CGFloat) -> CGFloat /* = CardLayout.cardWidth(available:) */; static func column(boxWidth: CGFloat) -> CGFloat /* (w − 3·gap)/2 */; static var stoneCellHeight: CGFloat /* 2·rowHeight + gap */; static func stoneSize(_ size: ValenceSizeGroup, column: CGFloat) -> CGSize }`. Box decision: the box takes the page column's width (361 pt on a 393 pt phone), not the mock's fixed 342, so it lines up with the object and the rows above it. Heights stay fixed minimums and the columns follow the width. Stone decision: a large stone is `0.55 × column` wide, and the others keep `CardLayout.versoStoneSize`'s proportions.
  - `enum WaxSealGeometry { static let lobes = 11; static func radii(seed: UInt64, radius: CGFloat) -> [CGFloat]; static func outline(seed: UInt64, in rect: CGRect) -> Path }`. The outline is a closed smooth curve (quad curves through the midpoints) over `lobes` radii in `[0.9 r, r]`, from a seeded generator (the `PostmarkNoise` seeding style).
  - `enum WaxSealImage { static func image(domain: UUID, strokes: [GlyphStroke]?, side: CGFloat, scale: CGFloat) -> Image?; static private(set) var renders: Int /* for tests */ }`. The cache key is (domain, side, scale). An `ImageRenderer` renders `WaxSealArt`, a `Canvas` with: burnt-sienna body `ObjectMaterials.hex(0xA0522D)` lit from the top leading corner, a raised rim 1.5 pt lighter `0xB8683F` with its shadow side deeper `0x7A3B1E`, a flat face, and the domain's glyph pressed in (the strokes fitted to 0.5 × side, drawn twice: deeper at +0.6 pt and lighter at −0.6 pt). The seed is `UInt64(StableHash.seed(domain))`. A failed render is remembered as nil and logged once (`Logger(subsystem: "app.pbbls.ios", category: "held-card")`), the `PostmarkNoiseImage` rule. Never render inside a `Canvas` closure.
  - `VersoStone(valence:glyph:palette:seed:size:)`: a new `var size: CGSize? = nil`, where nil keeps `CardLayout.versoStoneSize` (the verso's call is unchanged).

- [ ] **Step 1: Write the failing tests:**

```swift
@Suite("Pebble block layout") struct PebbleBlockLayoutTests {
    @Test func columns() { #expect(PebbleBlockLayout.column(boxWidth: 342) == 160.5) }
    @Test func stoneCell() { #expect(PebbleBlockLayout.stoneCellHeight == 179) }
    @Test(arguments: ValenceSizeGroup.allCases)
    func stoneFitsItsHollowWithRings(size: ValenceSizeGroup) {
        let column = PebbleBlockLayout.column(boxWidth: PebbleBlockLayout.boxWidth(available: 393))
        let stone = PebbleBlockLayout.stoneSize(size, column: column)
        #expect(stone.width <= column - 2 * PebbleBlockLayout.cellPadding)
        #expect(stone.height + 0.6 * stone.width <= PebbleBlockLayout.stoneCellHeight - 2 * PebbleBlockLayout.cellPadding)
    }
    @Test func sizesKeepTheirOrder() { /* small.width < medium.width < large.width */ }
}
@Suite("Wax seal") @MainActor struct WaxSealTests {
    @Test func seededEdge() {
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5) == WaxSealGeometry.radii(seed: 7, radius: 16.5))
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5) != WaxSealGeometry.radii(seed: 8, radius: 16.5))
        #expect(WaxSealGeometry.radii(seed: 7, radius: 16.5).allSatisfy { $0 >= 0.9 * 16.5 && $0 <= 16.5 })
    }
    @Test func rendersOncePerDomainAndSize() {
        let before = WaxSealImage.renders
        _ = WaxSealImage.image(domain: HeldCardFixtures.work, strokes: nil, side: 33, scale: 3)
        _ = WaxSealImage.image(domain: HeldCardFixtures.work, strokes: nil, side: 33, scale: 3)
        #expect(WaxSealImage.renders == before + 1)
        _ = WaxSealImage.image(domain: HeldCardFixtures.friends, strokes: nil, side: 33, scale: 3)
        #expect(WaxSealImage.renders == before + 2)
    }
}
```

- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run, expect PASS; lint.**
- [ ] **Step 5: Commit** `feat(ios): the pebble block's metrics and its wax seals`.

### Task 2.4: The block's views and the collections line

**Files:**
- Create in `apps/ios/Pebbles/Features/Path/Card/Block/`: `PebbleBlock.swift`, `PulpHollow.swift`, `StoneCell.swift`, `EmotionCell.swift`, `DomainsCell.swift`, `PolarityCell.swift` (with its `PolarityCurves` Canvas), `IntensityCell.swift` (with its `IntensityFigures` Canvas)
- Create: `apps/ios/Pebbles/Features/Path/Card/CollectionsLine.swift`
- Modify: `apps/ios/Pebbles/Theme/SpineType.swift` (three styles), `apps/ios/PebblesTests/SpineTypeTests.swift` (their rows)
- Modify: `apps/ios/Pebbles/Features/Path/Card/CardFocus.swift` (`case pebbleBlock`)

**Interfaces:**
- Consumes: Tasks 2.1–2.3; `ObjectGrain.fibre`'s tile (drawn as `TelegramObject` draws it); `FlatStone.medium` and `GraphicsContext.drawFlatStone(_:in:color:)` from `Wrap/Strip/CairnMark.swift` (reuse them; leave `DolmenMark` untouched); `BandLines.lines(widths:knotRun:maxWidth:)`; `CollectionMark`; `CardStrings.collectionsA11y`.
- Produces:
  - `SpineType.Style.blockLabel = Self(size: 10, weight: 650, trackingEm: 0.18, features: [.smallCaps], scaling: .text(.caption2))`, `.blockValue = Self(size: 13, weight: 400, italic: true, scaling: .text(.footnote))`, `.blockDomain = Self(size: 11, weight: 400, italic: true, scaling: .text(.caption2))`.
  - `struct PebbleBlock: View { init(content: PebbleBlockContent, pebble: MomentDetail.Pebble?, palette: EmotionPalette?, domains: [Domain], width: CGFloat, focus: AccessibilityFocusState<CardFocus?>.Binding? = nil, onEmptyTap: (() -> Void)? = nil) }`. The top row is an `HStack` of the stone cell (column wide, as tall as the right column) beside a `VStack` of the emotion and domains cells (each `minHeight: rowHeight`), and under it the band of polarity and intensity (`minHeight: bandHeight`), all with `gap` spacing and padding. The box is a `PulpHollow`-style raised slab: the pulp face, the fibre grain at `ObjectGrain.fibre.opacity`, a 1 pt lip on the top and leading edges, and a 1 pt shade on the bottom and trailing edges. `.accessibilityElement(children: .contain)`, with cells read in `PebbleBlockCell.allCases` order (`accessibilitySortPriority`). The stone cell carries `.cardFocus(focus, .pebbleBlock)`.
  - `struct PulpHollow: ViewModifier`, applied as `.pulpHollow(_ shape: PulpHollow.Shape, pulp: PulpPalette)` with `enum Shape { case cell, oval, round }`. It fills the hollow colour, draws the shade along the top and leading inner edges and the lip along the bottom and trailing ones, 1 pt each, with no blur.
  - Each cell takes `(content: PebbleBlockContent, ink: Color, pulp: PulpPalette)` and is **one** VoiceOver element labelled `PebbleBlockWords.accessibilityLabel`, with its figures `.accessibilityHidden(true)`. Emotion: the name in the emotion ink. Domains: three 37 pt round hollows in one row, a seal (`WaxSealImage`) in each filled one, the name under each (`blockDomain`, centred, wrapping, never truncated). When a pebble has no domains yet, the cell keeps one line of `blockDomain` height so the names' arrival does not grow it. Polarity: the value, then on the trailing side the three curves stacked `curvePitch` apart. Top to bottom: a smooth bell, a flat line with a centre dot, a sharp V, each `curve`-sized with a 1.6 pt stroke. The chosen curve is in the emotion ink; the others are blind (a shade stroke offset +0.5 pt under a lip stroke, no ink). Intensity: the value, then on the trailing side a 1 pt pressed ground line under three figures: a flat pebble (`drawFlatStone` 16 × 7), a menhir (the stone stood on end, 8 × 19, as `DolmenMark` turns its uprights), and a dolmen (two uprights and a capstone in `DolmenMark`'s proportions scaled to `figureBox`). The chosen figure is in the emotion ink; the others are blind. Stone: an oval hollow inset `cellPadding`, holding `VersoStone(…, size: PebbleBlockLayout.stoneSize(…))` centred, read as `accessibilityLabel(.stone, …)`.
  - `struct CollectionsLine: View { init(collections: [MomentDetail.CollectionRef], glyphs: [UUID: Glyph]) }`. Each collection is its mark and its name (`cardBandName`, `onSurface`) laid leading, wrapping by `BandLines.lines` with no knots (a small private `Layout`). Nothing is drawn when `collections` is empty. One VoiceOver element: `collectionsA11y` + ": " + the names as a list.

- [ ] **Step 1: Add the three styles and their `SpineTypeTests.rows` entries; run `SpineTypeTests`, expect PASS.**
- [ ] **Step 2: Build the views**, each with a `#Preview` on `HeldCardFixtures` in light and dark.
- [ ] **Step 3: Check on the simulator** with the previews: nothing animates at rest (Instruments' SwiftUI template shows no body updates while idle). A box with three seals scrolls without a hitch.
- [ ] **Step 4: Lint; commit** `feat(ios): the pebble block's cells and the collections line`.

### Task 2.5: On a pebble's page, and its renders

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Card/Logic/PageBlocks.swift` (`.collections`)
- Modify: `apps/ios/Pebbles/Features/Path/Card/MomentPageBlocks.swift` (draws `.collections`)
- Modify: `apps/ios/Pebbles/Features/Path/Card/HeldCardPageBlocks.swift` (the block below the rows)
- Modify: `apps/ios/Pebbles/Features/Path/Card/HeldCardPage.swift` (passes `refs.domains`, `collectionGlyphs`, `$focus`)
- Modify: `apps/ios/PebblesTests/Card/PageBlocksTests.swift`, `apps/ios/PebblesTests/Card/HeldCardStill.swift`, `apps/ios/PebblesTests/Card/HeldCardFixtures.swift` (a three-long-domain-names fixture, a five-domain payload, a fear palette)
- Create: `apps/ios/PebblesTests/References/PebbleBlockReferences.swift`

**Interfaces:**
- Produces: `PageBlocks.shown(words:hasVoice:isPebble:hasCollections:)`, where `hasCollections` defaults to `false` and appends `.collections` last on a pebble. `HeldCardPageBlocks` gains `domains: [Domain]`, `collectionGlyphs: [UUID: Glyph]` and `focus: AccessibilityFocusState<CardFocus?>.Binding?`, and draws `VStack(spacing: CardLayout.blocksGap) { MomentPageBlocks(…); PebbleBlock(content: .of(pebble), pebble: pebble, palette: …, domains: domains, width: …, focus: focus) }`. `.animation(.easeOut(duration: 0.25), value: turnDisabled)` already eases the load.

- [ ] **Step 1: Failing test** in `PageBlocksTests`: `collectionsLast() { #expect(PageBlocks.shown(words: "x", hasVoice: true, hasCollections: true) == [.date, .note, .voice, .privacy, .collections]) }` and `noCollectionsNoLine()`. Run, expect FAIL; implement; PASS.
- [ ] **Step 2: Wire the page** and `HeldCardStill` (it draws the block under its blocks when `showsBlocks`).
- [ ] **Step 3: Add `PebbleBlockReferences`**, nested under `References`, at 393 pt on the page ground. `@Test(arguments: ReferenceScheme.allCases)` for `filled` (joy, two domains, two collections), `threeKinds` (one image per `highlightSmall`, `neutralMedium`, `lowlightLarge`, fear palette), `longDomainNames`, `fiveDomainsShowThree` and `seeded` (`domains: []`). Then single-scheme `largestType` (`.accessibility5`) and `rightToLeft`. Also a measured test `seededBlockKeepsItsHeight`: the `seeded` block's rendered height equals `filled`'s for the same one-line domain names (`ImageRenderer` size, as `HeldCardPageReferences.longNoteLeavesTheCardAlone` measures).
- [ ] **Step 4: Render** (`-only-testing:PebblesTests/References/PebbleBlockReferences` and `HeldCardPageReferences`) and look at every PNG yourself against the spec's diagram and metrics. Then run `ios-renders.yml` on the branch (`suites: PebbleBlockReferences`) and send the light and dark PNGs to the maintainer: **the dark pulp is a proposal the maintainer validates on this render** before part 2 merges.
- [ ] **Step 5: Run the Card suites; lint; commit** `feat(ios): the pebble block on a pebble's page`.

---

## Part 3 — The empty block on a bare moment

### Task 3.1: The bare page ends on the empty block

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Card/BareMomentPage.swift` (`BarePlace` → `BareCall`)
- Modify: `Logic/PageBlocks.swift` (`.place` deleted), `MomentPageBlocks.swift` (the `place` builder goes)
- Modify: `apps/ios/Pebbles/Features/Path/Card/HeldCardPage.swift` (`bare`, `bareBlocks`, the announce)
- Modify: `apps/ios/Pebbles/Features/Path/Card/CardStrings.swift`, `Localizable.xcstrings`
- Test: `PageBlocksTests.swift`, `CardStringsTests.swift`, `BareKickerTests.swift` (if it reads `placeKicker`)

**Interfaces:**
- Consumes: `PebbleBlock(content: .empty, pebble: nil, palette: nil, domains: [], width:, onEmptyTap:)`.
- Produces:
  - `PageBlocks.shown(words:hasVoice:isPebble:hasCollections:)`. On a bare moment: `.note` when there are words, then `.voice`. It never contains `.place` (the case is deleted).
  - `BareMomentBlocks` draws `VStack(spacing: CardLayout.blocksGap) { MomentPageBlocks(…); PebbleBlock(.empty, onEmptyTap: onComplete); BareCall(…) }`.
  - `private struct BareCall` holds, with a draft only, the « You started this » kicker (`placeStartedKicker`, `sectionLabel`, header trait), then the primary button: « Make it a pebble », or « Continue » with a draft, then « Add a few words » under it while the moment has no note, exactly where it sits today (label, glyph, 44 pt target unchanged). « Not a pebble yet » and its sentence go.
  - The empty box: a tap anywhere calls `onEmptyTap` (`.contentShape(Rectangle()).onTapGesture`; not a `Button`, so VoiceOver gets no second copy of the action; the button below is the accessible route). Questions are in `pulp.muted`, all figures and hollows blind, and the stone hollow holds `PebbleBlockWords.stoneQuestion` in blind italic (`blockValue`, `pulp.muted`).
  - `CardStrings.blockHeading` = key `card.block.heading` ("Your pebble" / « Ton galet »). `placeKicker` and `placeBodyObject` and their catalog entries are deleted (no caller left).

- [ ] **Step 1: Failing tests** in `PageBlocksTests` (they replace `bareBlocks` and `pebbleHasNoPlace`):

```swift
@Test func bareWithWords() { #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: false) == [.date, .note, .voice]) }
@Test func bareWithoutWords() { #expect(PageBlocks.shown(words: nil, hasVoice: false, isPebble: false) == [.date]) }
```

In `CardStringsTests`: `blockHeading` resolves to "Your pebble" / « Ton galet »; drop `placeKicker` and `placeBodyObject` from its list. Run, expect FAIL.
- [ ] **Step 2: Implement.**
- [ ] **Step 3: Completion focus.** In `HeldCardPage`'s `.task(id: model.announcing)`: `focus = .pebbleBlock` and announce `CardStrings.blockHeading` in place of `versoHeading`. `MarkPrint` is unchanged: its `bareBlocks` (rows, empty block, call) fade out, then its `pebbleBlocks` (rows, collections, filled block) fade in. That is the spec's "same cheap crossfade", with no per-cell animation.
- [ ] **Step 4: Run the Card suites, expect PASS; lint. Open the catalog: nothing `New` or `Stale`.**
- [ ] **Step 5: Commit** `feat(ios): the empty pebble block on a bare moment`.

### Task 3.2: Renders of the bare page and the print

**Files:**
- Modify: `apps/ios/PebblesTests/References/HeldCardBareReferences.swift`, `PebbleBlockReferences.swift`

- [ ] **Step 1:** Add `PebbleBlockReferences.empty` (both schemes) and `emptyLargestType`. Keep every existing `HeldCardBareReferences` test (`bare`, `bareDraft`, `bareVoiceOnly`, `print(t:)` at 0.15 / 0.5 / 0.6 / 0.9, `printToOtherModel`, `printClassic`); they now show the empty block.
- [ ] **Step 2: Render and look:** the box at t = 0.6 is mid-crossfade with its top fixed, and t = 0.9 shows the filled block, its emotion inked.
- [ ] **Step 3: Simulator, signed in to a throwaway account the maintainer provides:** open a bare moment and tap the box (the Complete flow opens); complete it and watch the mark land, then the boxes crossfade. VoiceOver lands on the stone cell and hears « Ton galet ». Repeat under Reduce Motion (crossfade only).
- [ ] **Step 4: Commit** `test(ios): renders of the empty pebble block`.

---

## Part 4 — No verso, no turn, no face

### Task 4.1: The face leaves the request, the host and the snapshot

**Files:**
- Modify: `Card/HeldCardRequest.swift`, `Card/HeldCardHostModel.swift`, `Card/HeldCardSnapshot.swift`, `Card/Logic/CardFlight.swift`, `Card/Logic/PrintStart.swift`, `Card/HeldCardHost.swift` (its `beginClose` call)
- Modify: `Spine/SpineOpen.swift`, `Spine/StonePressRequests.swift` (delete `CardFace`), `Spine/Feed/SpinePebble.swift`, `Spine/Feed/SpineObjectRow.swift`, `Spine/SpineWeekView.swift`, `Spine/SpinePager.swift`, `Spine/Debug/SpineFixtureWeek.swift`, `Spine/Debug/SpineLabView.swift`, `PathView.swift`
- Test: `CardFlightTests`, `HeldCardFlightStateTests`, `HeldCardHostModelTests`, `PrintRestoreTests`, `HeldCardSnapshotTests`; rewrite `CardFaceRequestTests` as `SpineOpenRequestTests`

**Interfaces:**
- Produces:
  - `HeldCardRequest.init(momentId:seed:soulOrder:origin:onChanged:)` and `init(_ open: SpineOpen, origin:onChanged:)`, both without a face.
  - `struct SpineOpen { let momentId: UUID; let summary: MomentSummary; let soulOrder: [String] }`.
  - `SpineFeedContext.onOpen: (MomentSummary) -> Void`.
  - `SpinePebble`: `pressStone` does exactly what `pressSlot` does (plays the press, opens at once). `PendingOpen`, `pendingOpen` and its `.task` are deleted, and so is the 360 ms wait (`StoneMotion.openDelay`, if nothing else reads it).
  - `CardFlight.heldCardFlies(printing:leaving:reduceMotion:)` and `CardFlight.opensFlying(_:sourceRect:reduceMotion:[among:])`, with no face check.
  - `HeldCardHostModel` loses `committedFace`, `faceCommitted(_:)` and `land(_:)`, and `startPrinting` no longer sets a face. `restore(_:)` builds the request without one.
  - `HeldCardSnapshot { momentId; printingFor }`, with `CodingKeys` `momentId, printingFor`. Decoding ignores any `face` key.
  - `PrintStart` loses `endFace`; `cutsShort` stays.
  - `CardFace` is deleted.

- [ ] **Step 1: Failing tests:**

```swift
// HeldCardSnapshotTests
@Test func legacyFaceIsIgnored() throws {
    let data = Data(#"{"momentId":"0B7C3F5E-2D41-4A8E-9F6B-1C2D3E4F5A01","face":"verso"}"#.utf8)
    let snapshot = try #require(HeldCardSnapshot.decoded(from: data))
    #expect(snapshot.printingFor == nil)
    #expect(String(decoding: try #require(snapshot.encoded), as: UTF8.self).contains("face") == false)
}
// CardFlightTests
@Test func stonePressFlies() { #expect(CardFlight.opensFlying(seededPhotoRequest, sourceRect: slot, reduceMotion: false)) }
@Test func closeFliesUnlessPrintingLeavingOrStill() {
    #expect(CardFlight.heldCardFlies(printing: false, leaving: false, reduceMotion: false))
    #expect(!CardFlight.heldCardFlies(printing: true, leaving: false, reduceMotion: false))
}
// SpineOpenRequestTests (from CardFaceRequestTests): the seed, the persons order and the origin ride along.
```

Delete the face assertions from `HeldCardHostModelTests` (lines asserting `.face == .verso`) and from `PrintRestoreTests`. Run, expect a compile failure.
- [ ] **Step 2: Implement** across the files above. `HeldCardPage` still holds its `CardTurnModel` until Task 4.2: start it on `.recto`, and drop its `onChange(of: turn.face)` and `onChange(of: turn.landing)` host calls.
- [ ] **Step 3: Run** the Card and Spine suites, expect PASS; lint.
- [ ] **Step 4: Commit** `feat(ios): a stone press opens the page as a slot press does`.

### Task 4.2: The verso and the turn go

**Files:**
- Modify: `Card/PebbleCard.swift` (the shell around `CardRecto` only), `Card/HeldCardPage.swift` (no `turn`; `cutShortIfRestored` no longer resets a turn; focus on open is `.title`), `Card/MomentPageBlocks.swift` + `Card/HeldCardPageBlocks.swift` + `Card/BareMomentPage.swift` (no `turn`, no `stone` for the miniature; the date row is the dateline alone), `Card/CardFocus.swift` (no `.versoHeading`), `Card/CardStrings.swift`, `Card/CardColors.swift`, `Card/Logic/CardLayout.swift`, `Theme/SpineType.swift`, `Localizable.xcstrings`, `PebblesTests/Card/HeldCardStill.swift`, `HeldCardPrintStill.swift`, `References/HeldCardReferences.swift`, `References/HeldCardPageReferences.swift`
- Delete (each after a grep shows no caller left): `CardVerso.swift` (with `VersoFrame`, `VersoStack`), `PostmarkRow.swift`, `Logic/ValenceLockup.swift`, `CardTurnModel.swift`, `CardTurnEffect.swift` (with `CardFaceVisibility`), `CardTurnMotion.swift`, `TurnPanFallback.swift`, `Logic/TurnGeometry.swift`, `FaceMiniature.swift`, `FaceStack.swift`, `CardFooter.swift` (`FooterLayout`), `Logic/FooterArrangement.swift`, and `CollectionBand.swift` (`CollectionBand`, `BandFlow`). Delete their suites: `CardTurnModelTests`, `FaceStackTests`, `TurnGeometryTests`, `TurnPerspectiveProbeTests`, `ValenceLockupTests`, `FooterArrangementTests`, `PebbleCardHeightTests` (every test there compares faces), `References/HeldCardTurnReferences.swift`, and the `BandFlow`/`footer` tests in `CardFlowTests` (its `BandLines` tests stay).
- **Stay:** `VersoStone` (the stone cell draws it), `DomainPostmark` (`PebblePostmark` draws it), `CollectionMark`, `Logic/BandLines.swift` (`CollectionsLine`), `TurnSettle` (`HeldCardHost`'s edge-swipe close uses `target`), `GhostStone` and `CardLayout.versoStoneSize` (the valence picker), `CardStrings.collectionsA11y`, `CardColors.highlightRamp` (`LitStoneTonesTests` exercises it, and leave its fate to a later pass). Trim the `CardLayout`/`CardColors`/`CardStrings`/`SpineType` members whose only readers were deleted, along with their test rows (grep each: `turnTarget`, `miniature*`, `postmark*`, `band*`, `versoMat*`, `matRuleAlpha`, `panelRuleAlpha`, `bandPaperK`, `postmarkInkSlot`, `turn*` strings, `versoHeading`, `domainsA11y`, `cardTurnTarget`, `cardLockupSpan`, `cardEmotion`, `lockupWord` if the record flow does not read it). The catalog entries of deleted keys go once Xcode marks them stale.

**Interfaces:**
- Produces: `PebbleCard(detail:pebble:palette:ratio:width:soulGlyphs:soulOrder:focus:model:markLanding:)`, without `domains`, `collectionGlyphs`, `turn`, `turnByDrag` or `turnDisabled`. `MomentPageBlocks(dateline:datelineLabel:words:hasVoice:visibility:turnDisabled:…)` loses `turn` and `stone`. `HeldCardStill` loses `face` and `progress`. `CardFocus { case title, pebbleBlock }`.

- [ ] **Step 1: Make the cuts**, compiling after each file group.
- [ ] **Step 2: `grep -rn "CardVerso\|CardTurn\|TurnPan\|FaceStack\|FaceMiniature\|FooterLayout\|ValenceLockup\|PostmarkRow\|CollectionBand\|versoHeading\|CardFace" apps/ios`** returns nothing but comments, which you then fix.
- [ ] **Step 3: Run the whole test target** (`-only-testing:PebblesTests`), expect PASS. Render `HeldCardReferences` and `HeldCardPageReferences` (now without `photoVerso`, `stressVerso` and `fullPageVerso`): the card at rest is unchanged and the turn control has gone from the date row. Lint.
- [ ] **Step 4: Simulator:** a stone press opens and flies like a card press; a horizontal drag on the card scrolls nothing and turns nothing; the edge-swipe close still works; a relaunch mid-print lands at rest.
- [ ] **Step 5: Commit** `feat(ios): the opened card no longer turns`.

---

## Part 5 — The header and the page order

### Task 5.1: The header date and the menu's Share

**Files:**
- Modify: `Card/Logic/CardDateline.swift`, `Card/HeldCardMenu.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/CardShareSheet.swift`
- Test: `CardDatelineTests.swift`, `HeldCardMenuTests.swift`

**Interfaces:**
- Produces:
  - `CardDateline.header(_ date: Date, calendar: Calendar, locale: Locale) -> String`: weekday abbreviated, day, month abbreviated, year, then " · " and `time`, with the first letter capitalised in `locale`.
  - `HeldCardMenu.items(hasPebble:shareURL:share:editMoment:editPebble:changeCard:delete:)`, with `share: (URL) -> Void`. "Share" (existing key, icon `.uploadBox`) comes first, and only when `shareURL != nil`.
  - `struct CardShareSheet: UIViewControllerRepresentable { let url: URL }`, a `UIActivityViewController`, as `FilterLabShareSheet` does. That one is private to the lab, so do not move it.

- [ ] **Step 1: Failing tests:**

```swift
@Test func headerFrench() throws {
    #expect(CardDateline.header(try #require(saturday), calendar: try paris(), locale: Locale(identifier: "fr_FR")) == "Sam. 12 déc. 2026 · 20:30")
}
@Test func headerEnglish() throws {   // the expected string is the one this ICU prints for these styles; record it once, then pin it
    #expect(CardDateline.header(try #require(saturday), calendar: try paris(), locale: Locale(identifier: "en_GB")) == "Sat 12 Dec 2026 · 20:30")
}
@Test func publicPebbleSharesFirst() {
    let items = HeldCardMenu.items(hasPebble: true, shareURL: URL(string: "https://pbbls.app/p/x"), share: { _ in }, …)
    #expect(items.map(english) == ["Share", "Edit moment", "Edit pebble", "Change card", "Delete"])
}
@Test func privatePebbleHasNoShare() { /* shareURL nil → no "Share" */ }
```

Here `saturday = ISO8601Flexible.parse("2026-12-12T19:30:00Z")`. Run, expect FAIL.
- [ ] **Step 2: Implement; run, expect PASS; lint.**
- [ ] **Step 3: Commit** `feat(ios): the header's date and a share item in the menu`.

### Task 5.2: The final page order and the sharing row

**Files:**
- Modify: `Card/Logic/PageBlocks.swift`, `Card/MomentPageBlocks.swift`, `Card/HeldCardPageBlocks.swift`, `Card/BareMomentPage.swift`
- Test: `PageBlocksTests.swift`

**Interfaces:**
- Produces:
  - `enum PageBlock: Hashable { case sharing, note, voice, collections }`. `.date` and `.privacy` are deleted.
  - `PageBlocks.shown(words:hasVoice:isPebble:hasCollections:)`. A pebble gets `[.sharing] + note? + voice? + collections?`; a bare moment gets `note? + voice?`, and may get `[]`.
  - `MomentPageBlocks(words:hasVoice:visibility:collections:collectionGlyphs:voice:)`, without `dateline`, `datelineLabel` or `turnDisabled`. `.sharing` draws the visibility glyph (16 pt) and `visibility.label` in `cardFooterGrade` small caps, with no sentence. It is one VoiceOver element reading label + ". " + explanation. The 1 pt `cardRule` between rows stays (never before the first or after the last). The pebble block follows the rows `CardLayout.blocksGap` below, as in part 2.
  - `CardDateline.text` is deleted if nothing reads it any more (the stills move to `header`).

- [ ] **Step 1: Failing tests** (replacing every older `shown` expectation):

```swift
@Test func pebbleOrder() { #expect(PageBlocks.shown(words: "x", hasVoice: true, isPebble: true, hasCollections: true) == [.sharing, .note, .voice, .collections]) }
@Test func pebbleMinimum() { #expect(PageBlocks.shown(words: "  \n", hasVoice: false, isPebble: true, hasCollections: false) == [.sharing]) }
@Test func bareNothing() { #expect(PageBlocks.shown(words: nil, hasVoice: false, isPebble: false, hasCollections: false) == []) }
@Test func bareHasNoSharingRow() { #expect(!PageBlocks.shown(words: "x", hasVoice: true, isPebble: false, hasCollections: true).contains(.sharing)) }
```

Run, expect FAIL.
- [ ] **Step 2: Implement; run, expect PASS; lint.**
- [ ] **Step 3: Commit** `feat(ios): sharing, note, voice and collections above the pebble block`.

### Task 5.3: The Liquid Glass header

**Files:**
- Modify: `Card/CardTopBar.swift`, `Card/HeldCardPage.swift` (date, share sheet), `PebblesTests/Card/HeldCardStill.swift`, `References/HeldCardPageReferences.swift`, `References/HeldCardBareReferences.swift`

**Interfaces:**
- Produces: `CardTopBar(date: String?, dateLabel: String?, menuItems: [PebblesMenuItem], isDisabled: Bool, onBack: () -> Void)`. ‹ on the leading side and ⋯ on the trailing side, each a 44 pt circle wearing glass through a private `glassCircle()` modifier copied from `SoulChooserBottomBar`'s (`glassEffect(.regular.interactive(), in: Circle())` on iOS 26, `surfaceContainerHigh` circle below it). The held card's bar is a custom view that fades with `host.chrome`, not a navigation toolbar, so it cannot inherit the system's glass; the `#available` gate follows that file's precedent. Between them, centred: the date in `.spineType(.entryTime)`, `onSurface`, one line, two centred lines at accessibility sizes, never under a button (a three-slot `HStack` with the buttons `fixedSize`). The date is the shown detail's (the seed's on a seeded open) and is nil on the blank placeholder. VoiceOver reads it as one element, after Back.
- `HeldCardPage`: `@State private var sharing: SharedLink?` (an `Identifiable` wrapper over `URL`), set by the menu's Share and presented as `.sheet(item:) { CardShareSheet(url: $0.url) }`. Opening the sheet stops the voice (add `sharing != nil` to `VoicePlaybackStops`' `isLeaving`).

- [ ] **Step 1: Implement.**
- [ ] **Step 2: Renders:** in `HeldCardPageReferences`, `showsBar: true` on `fullPage` and `bareMinimum`, plus `headerLargestType` (accessibility 5, the French Wednesday-in-September date, `locale: fr_FR`). Look: two lines, centred, the buttons untouched. Update `largestType` and `rightToLeft` (‹ trails in RTL).
- [ ] **Step 3: Run the whole test target, expect PASS; lint; open the catalog (nothing `New` or `Stale`).**
- [ ] **Step 4: Commit** `feat(ios): the date in the header, between two glass buttons`.

---

## Task 6: Proof and PRs

- [ ] **Step 1: Simulator pass**, signed in to a throwaway account the maintainer provides, light and dark, side by side with `boite2/`:
  - Open a photo pebble from the Path by the card and then by its stone: both fly, and the page reads header, object, sharing, note, voice, collections, block.
  - Share a public pebble from ⋯.
  - Open a bare moment, tap the box, complete it, and watch the mark land and the box crossfade.
  - Open a moment from a soul's list (no seed).
  - VoiceOver order: Back, date, More, object, sharing, note, voice, collections, then the stone, emotion, domains, polarity and intensity cells. Each cell is one element reading "label, value".
  - Turn on Reduce Motion and accessibility 5 and repeat.
  - Weight: Instruments shows no body updates at rest on the opened page, and memory stays flat after opening ten pebbles with seals.
- [ ] **Step 2: Device pass** on the maintainer's iPhone, with the maintainer, against `boite2/` (the bottom band at 2× against `bande2/`/`bande3/`). The maintainer validates the dark pulp here if they have not already done so on the part 2 render.
- [ ] **Step 3: Stack and PRs.** `gh stack init` the five branches in order, `gh stack submit --auto` (draft). Each body lists its key files and `Data safety: no change`, and the top part carries `Resolves #NNNN`. Labels and milestone are as confirmed with the maintainer. Write no Kritik finding id in any body.
- [ ] **Step 4: Arkaik.** Through `arkaik-mcp` (`ARKAIK_TOKEN` exported), set the held-card view's acceptances to `development` when part 2 opens, and update its description: no verso, a pebble block. If the tools are unavailable, say so and stop. Never touch `docs/arkaik/bundle.json`.
- [ ] **Step 5: Build journal.** One pebble for the whole stack: `node scripts/journal/drop-pebble.mjs --size medium --valence highlight --collection iOS --emotion <honest slug> --title "The pebble block replaces the verso" --image <a part 2 render>`, with a 1–3 sentence first-person journal entry in plain words.
