# iOS opened moment page (moment objects, part 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The opened card is the Path card scaled up with nothing added; the full date, the turn control, the note, the magnéto and the privacy are printed on the page below it.

**Architecture:** `PebbleCard` stops drawing the leaf and the footer. A new `MomentPageBlocks` view, owned by `HeldCardPage` and outside the flight, draws the four blocks at the card's width. The voice is the existing `VoiceMachineHost` inline, driven by the existing listening model, replacing the chip and its sheet on this page and on the bare moment page.

**Tech Stack:** SwiftUI (iOS 17), `@Observable`, Swift Testing, reference images under `PebblesTests/References`.

**Spec:** `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md`, section "Part 1 — the opened page". Parts 2 and 3 get their own plans after the device pass of this one. The reference board is `apps/ios/build/card-exploration/k/` (study k4, "la page nue"; git-ignored, this worktree).

## Global Constraints

- iOS 17 APIs only, no `if #available`. `@Observable`, never `ObservableObject`. Swift Testing, never XCTest. `os.Logger`, never `print`.
- Colours through `Color.pebbles.<role>` only (`ThemeLiteralsTests` fails otherwise). Type through `.spineType(...)` roles.
- User-facing strings live in `Localizable.xcstrings` with `en` and `fr` values; no entry left `New` or `Stale`. This plan reuses existing keys and should add none.
- No refactor beyond what the plan names. Delete only code with no caller left anywhere (grep before deleting).
- iOS only. No migration, no RPC, no Android or web change. PR body says `Data safety: no change`.
- Branch from updated `main`, named `feat/1740-ios-opened-moment-page` (the `-ios` slug is required). Ask the maintainer for the issue number, labels and milestone before opening the PR.
- Tests run on a simulator and a `-derivedDataPath` private to this worktree (never the shared "iPhone 17" or the global DerivedData). After `xcodegen generate`, remove this worktree's `Build` folder before trusting a build.
- Reference images fail on this Mac on untouched `main`: locally, compare against a baseline run of `main`; the real gate is CI, re-baselined with the `rebaseline-ios-screenshots` label, added alone.
- Commit messages: `feat(ios): …`, one logical change each, ending with the session's Co-Authored-By line.

## Review Focus

1. **A very long note** (several thousand characters): the page scrolls, the card keeps its size, the blocks never overlap. Pinned by `longNote` in Task 4.
2. **Nothing below but the essentials** (no photo, no note, no voice): date row and privacy only, no stray rule or gap. Pinned by `bareMinimum` in Task 4.
3. **A voice that cannot be played** (signed URL or download fails): the machine stays, the existing "can't be played right now" line shows under it, the rest of the page works. Pinned by `voiceUnavailable` in Task 2.
4. **Largest Dynamic Type**: the date and the turn control stack instead of colliding, the turn target stays 44 pt. Pinned by `largestType` in Task 4.
5. **A seeded open** (the card drawn before the moment loads): the note and the voice are absent then arrive; they ease in below without moving the card, and the turn control is disabled until the load. Pinned by `seededBlocks` in Task 1 and checked on the simulator in Task 5.

---

### Task 1: The page blocks

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Card/MomentPageBlocks.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/CardTurnMotion.swift`
- Create: `apps/ios/Pebbles/Features/Path/Card/Logic/PageBlocks.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Card/PebbleCard.swift` (the button's turn moves out; nothing visible changes yet)
- Test: `apps/ios/PebblesTests/Card/PageBlocksTests.swift`

**Interfaces:**
- Consumes: `CardTurnModel`, `CardDateline.text(_:calendar:locale:)`, `FooterLayout`, `FaceMiniature`, `CardStrings.turn*`, `Visibility.label` / `.explanation` / `.systemImageName`, `TurnSettle.half`, `CardLayout`.
- Produces:
  - `enum PageBlock: Hashable { case date, note, voice, privacy }`
  - `enum PageBlocks { static func shown(words: String?, hasVoice: Bool) -> [PageBlock] }` — always `.date` first and `.privacy` last; `.note` when the trimmed words are not empty; `.voice` when `hasVoice`.
  - `enum CardTurnMotion { @MainActor static func turn(_ turn: CardTurnModel, reduceMotion: Bool) }` — the body of today's `PebbleCard.turnByButton` and `land`, unchanged (0.42 s spring without bounce; 0.15 s crossfade under Reduce Motion).
  - `struct MomentPageBlocks<Voice: View>: View` with `init(dateline: String, datelineLabel: String, words: String?, visibility: Visibility, turn: CardTurnModel, stone: Color, turnDisabled: Bool, focus: AccessibilityFocusState<CardFocus?>.Binding?, @ViewBuilder voice: () -> Voice?)`.

- [ ] **Step 1: Write the failing tests** in `PageBlocksTests.swift`

```swift
@Suite("Page blocks") struct PageBlocksTests {
    @Test func bareMinimum() { #expect(PageBlocks.shown(words: nil, hasVoice: false) == [.date, .privacy]) }
    @Test func blankWordsAreNoNote() { #expect(PageBlocks.shown(words: "  \n", hasVoice: false) == [.date, .privacy]) }
    @Test func everything() { #expect(PageBlocks.shown(words: "Hi", hasVoice: true) == [.date, .note, .voice, .privacy]) }
    @Test func seededBlocks() {
        // A seed has no words and no voice yet: the same call, so the blocks grow in place after the load.
        #expect(PageBlocks.shown(words: nil, hasVoice: false).first == .date)
    }
}
```

- [ ] **Step 2: Run them, expect a compile failure** (`PageBlocks` undefined)

Run: `cd apps/ios && xcodegen generate && xcodebuild test -scheme Pebbles -destination 'platform=iOS Simulator,name=<this worktree's simulator>' -derivedDataPath build/dd-cards -only-testing:PebblesTests/PageBlocksTests`

- [ ] **Step 3: Implement `PageBlocks.shown`.**

- [ ] **Step 4: Move the button's turn to `CardTurnMotion.turn`**; `PebbleCard.turnByButton` calls it. The drag code stays in `PebbleCard`.

- [ ] **Step 5: Implement `MomentPageBlocks`.** A `VStack` at the offered width, on the page ground, no container, a 1 pt `Color.pebbles.cardRule` hairline between blocks (never before the first or after the last), in `PageBlocks.shown` order:
  - **date**: `FooterLayout { dateline; turn control }`. The dateline in the mono date role the Spine already uses for times, `onSurfaceVariant`, leading. The turn control is today's footer button moved as is (small caps "Turn", the face it leads to, `FaceMiniature`, 44 pt target, same accessibility labels), as an `Animatable` view reading `turn.progress` so it names the other face from the half, as `TurnFooter` does; it calls `CardTurnMotion.turn`; `.disabled(turnDisabled)`.
  - **note**: the words, `.spineType(.cardLeafBody)`, `onSurface`, leading, selectable off, `fixedSize` vertically.
  - **voice**: the `voice()` content, centred.
  - **privacy**: today's `CardFooter.privacy` block (glyph, grade, sentence, one accessibility element).
  - VoiceOver order within the blocks is top to bottom; the dateline keeps the label "date, emotion" from the caller (pass the label in `dateline`'s accessibility label via a second init parameter `datelineLabel: String`).

- [ ] **Step 6: Run the suite, expect PASS; run `npm run lint --workspace=@pbbls/ios`, expect no violation.**

- [ ] **Step 7: Commit** — `feat(ios): the opened page's blocks below the card`

### Task 2: The magnéto inline

**Files:**
- Create: `apps/ios/Pebbles/Features/PebbleMedia/Voice/MomentVoiceMachine.swift`
- Modify: `apps/ios/Pebbles/Features/PebbleMedia/Voice/VoicePlaybackStops.swift`
- Test: `apps/ios/PebblesTests/Voice/MomentVoiceMachineTests.swift` (place it beside the existing voice tests; follow their folder)

**Interfaces:**
- Consumes: `VoiceListeningSheetModel(voice:player:date:allowsRedo:onFirstPlay:onRetry:)`, `VoiceMachineHost(model:)`, `VoiceListeningContent` (reuse it only if it draws correctly outside a sheet; otherwise draw the host and the existing "can't be played right now" line directly), `VoicePlayback.play(storagePath:repo:)`.
- Produces:
  - `struct MomentVoiceMachine: View` with `init(voice: VoiceNote, playback: VoicePlayback, date: Date?)`. Listening only: `allowsRedo: false`, `onRetry: nil`, no remove. First play loads through `playback.play`, exactly as `MomentVoiceRow.play` does today (same logger category, same missing-service error). `.onDisappear { playback.stop() }`.
  - `VoicePlaybackStops` without its `face` parameter and without the "stop when the face is not the recto" rule. Its three other rules stay.

- [ ] **Step 1: Write the failing tests**: `firstPlayLoadsOnce` (two taps while the load runs start one load, using the existing fake repository the voice tests use), `voiceUnavailable` (a repository that throws leaves `player.state == .unavailable` and the machine's snapshot blocks its keys), `stopOnLeave` (after `playback.stop()` a load in flight never toggles). Assert on `VoiceListeningSheetModel` and `VoicePlayback`, not on views.
- [ ] **Step 2: Run, expect failure.** Same command with `-only-testing:PebblesTests/MomentVoiceMachineTests`.
- [ ] **Step 3: Implement `MomentVoiceMachine`**; the host scales itself to the offered width (never below 0.9 of its natural size; at 0.9 the caller's column is wide enough on every supported phone, check on the smallest simulator).
- [ ] **Step 4: Drop `face` from `VoicePlaybackStops`** and from its one caller's argument list (`HeldCardPage`), leaving the page otherwise unchanged for now.
- [ ] **Step 5: Run the voice suites and lint, expect PASS.**
- [ ] **Step 6: Commit** — `feat(ios): the voice machine inline on a moment's page`

### Task 3: The card stops growing; the page takes over

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Card/CardRecto.swift` (no leaf)
- Modify: `apps/ios/Pebbles/Features/Path/Card/PebbleCard.swift` (no footer)
- Modify: `apps/ios/Pebbles/Features/Path/Card/HeldCardPage.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Card/BareMomentPage.swift` (voice row → `MomentVoiceMachine`)
- Modify: `apps/ios/PebblesTests/Card/HeldCardStill.swift`
- Delete, if grep shows no caller: `Card/CardLeaf.swift`, `Card/CardFooter.swift`'s `CardFooter` struct (keep `FooterLayout`, which the date row uses, and `Logic/FooterArrangement.swift`), `MomentVoiceRow` in `PebbleMedia/Voice/VoicePlayback.swift`. `VoiceChip` and the listening sheet stay: the record step and the edit sheet use them.

**Interfaces:**
- Consumes: Task 1's `MomentPageBlocks`, Task 2's `MomentVoiceMachine`.
- Produces: `PebbleCard` with the same initialiser minus nothing (parameters unchanged; `turnDisabled` now only gates the drag). `HeldCardStill` gains `var showsBlocks = true`.

- [ ] **Step 1: `CardRecto` passes no leaf** to `SpineCardFace` (make the parameter optional there if it is not; the Path's own call must be unaffected). The dateline's VoiceOver label moves to the page's date block.
- [ ] **Step 2: `PebbleCard` removes `TurnFooter`** and its print opacity. The shell now holds the panel alone.
- [ ] **Step 3: `HeldCardPage.page(_:)`**, card-at-rest branch: a `VStack(spacing: 20)` of the card, then `MomentPageBlocks` at `CardLayout.cardWidth(available: pageWidth)`, centred, with `voice: { detail.voice.map { MomentVoiceMachine(voice: $0, playback: voicePlayback, date: detail.happenedAt).id($0.id) } }`, `turnDisabled: model.detail == nil`, and `.opacity(host.chrome)` so the blocks fade with the top bar and never fly. Add `.animation(.easeOut(duration: 0.25), value: model.detail != nil)` on the blocks so a seeded open grows them in place.
- [ ] **Step 4: The print branch**: the blocks are drawn under `CardPrint` with opacity `PrintPart.footer.alpha(CompletionMotion.print(t))` and no hit testing, so they arrive as the footer did.
- [ ] **Step 5: `BareMomentPage`** replaces `MomentVoiceRow` with `MomentVoiceMachine`, same position and paddings.
- [ ] **Step 6: `HeldCardStill`** draws `MomentPageBlocks` under the card when `showsBlocks`, with a preview machine (`VoiceMachineHost(snapshot:send:)` on a recorded snapshot, as `VoiceMachineReferences` does) in place of the live one.
- [ ] **Step 7: Delete what lost its last caller**; `grep -rn "CardLeaf\|CardFooter(\|MomentVoiceRow" apps/ios` must return nothing but comments you then fix.
- [ ] **Step 8: Run the whole test target** (`-only-testing:PebblesTests`, then separately `-only-testing:PebblesTests/References`). Expected: logic suites PASS; reference suites `HeldCardReferences`, `HeldCardTurnReferences`, `HeldCardBareReferences` differ (that is the change); every other suite is byte-identical to a baseline run of `main` on this Mac. A difference anywhere else, the Spine suites above all, is a bug: the Path must not move.
- [ ] **Step 9: Commit** — `feat(ios): the opened card is the path card, the rest is on the page`

### Task 4: References for the page

**Files:**
- Create: `apps/ios/PebblesTests/References/HeldCardPageReferences.swift`
- Modify: `apps/ios/PebblesTests/Card/HeldCardFixtures.swift` (a long-note detail, a no-photo-no-note-no-voice detail)

**Interfaces:**
- Consumes: `HeldCardStill`, `ReferenceScheme`, the `References` root and its helpers, as `HeldCardReferences` uses them.

- [ ] **Step 1: Add the suite** nested under `References`, each test `@Test(arguments: ReferenceScheme.allCases)` unless noted:
  - `fullPage` — photo, note, voice, public visibility, recto.
  - `fullPageVerso` — the same, verso: the voice block is still there, the turn control names the moment.
  - `bareMinimum` — no photo, no note, no voice.
  - `longNote` — a 3,000-character note: the still's height grows, the card's does not (assert the card's frame height equals `fullPage`'s card for the same photo).
  - `largestType` — one scheme, accessibility size 5: the date row is stacked.
  - `rightToLeft` — one scheme, `.environment(\.layoutDirection, .rightToLeft)`.
- [ ] **Step 2: Run, look at every PNG yourself** against board k4 and the existing card references, and fix what reads wrong (rules, spacing, type roles) before going on.
- [ ] **Step 3: Commit** — `test(ios): references for the opened moment page`

### Task 5: Proof and PR

- [ ] **Step 1: Simulator pass**, signed in, on this worktree's simulator: open a photo moment from the Path (the card flies and lands at the size of its Path self scaled, nothing appears on it; the blocks fade in after); turn by drag and by the control; play, pause and let the voice end, on both faces; close while it plays (it stops); open a moment seeded from the Path and watch the note arrive; open a bare moment with a voice; complete a bare moment and watch the print, blocks arriving last; delete from the menu. VoiceOver order on the recto: title, the card's content, date, turn, note, voice keys, privacy. Reduce Motion on: same checks.
- [ ] **Step 2: Device pass** on the maintainer's iPhone, side by side with board k4, with him.
- [ ] **Step 3: Strings**: open `Localizable.xcstrings`; no entry `New` or `Stale`; remove keys whose last use was deleted only if Xcode marks them stale.
- [ ] **Step 4: `npm run lint --workspace=@pbbls/ios`** and the full test target, green apart from the references named in Task 3.
- [ ] **Step 5: Open the PR** (title `feat(ios): the opened moment page`, body starting `Resolves #<issue>`, key files, `Data safety: no change`, labels and milestone confirmed with the maintainer), then add the `rebaseline-ios-screenshots` label alone and review the committed PNGs.
- [ ] **Step 6: Arkaik**: move the held-card view to `development` through the `arkaik-mcp` tools if its description changes; if the tools are unavailable, say so and stop. Drop the build-journal pebble (`--collection iOS`, with a screenshot).
