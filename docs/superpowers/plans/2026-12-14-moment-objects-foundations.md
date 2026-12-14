# Moment objects, foundations (part 2, stack 1 of 4) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A pebble can store a card model, iOS reads and writes it, and today's card is drawn through a model contract, with no visible change in the app.

**Architecture:** A nullable `pebbles.skin` slug travels through `complete_pebble`, `path_moments` and `v_moments_full`; `path_moments` also returns a short excerpt of the note. On iOS a `MomentObject` contract (a slug, its needs, one view from a snapshot at a width) draws the card on the Path and on the opened page; `classic` is today's card moved onto it. A Debug lab shows every registered model so later stacks can add models before a picker exists.

**Tech Stack:** Postgres (Supabase migrations, plpgsql and sql functions), TypeScript contract harness, SwiftUI (iOS 17), Swift Testing, `gh stack`.

**Spec:** `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md`, section "Part 2 — models" ("The stored choice", "The contract"). Boards: `apps/ios/build/card-exploration/` (git-ignored, this worktree).

## The four stacks of part 2

Part 2 is too large for one stack. Each stack below ships alone and gets its own plan when it starts.

1. **Foundations** (this plan): data, iOS decode and encode, the contract with `classic` on it, the lab. Nothing changes on screen.
2. **Models**: the shared pebble forms (ink stamp, postmark, drawn stone without rings), then `instant`, `old-print`, `tag`, `telegram`, `cassette`, one PR each, each judged on the device from the lab.
3. **Choosing**: the proposal table, saving the proposal at completion, the "Sa carte" screen after the stone ceremony, landing on the object, "Changer de carte" in the card's menu.
4. **The Path without the rail**, with the week calendar.

## Parts of this stack (bottom to top)

| Part | Branch | Issue | PR title |
|---|---|---|---|
| A | `feat/1742-pebble-skin-db` | #1742 | `feat(db): a pebble stores its card model` |
| B | `feat/1743-ios-pebble-skin-wire` | #1743 | `feat(ios): read and write a pebble's card model` |
| C | `feat/1743-ios-moment-object-contract` | #1743 | `feat(ios): today's card through the moment object contract` |
| D | `feat/1743-ios-moment-object-lab` | #1743 | `feat(ios): a lab for moment objects` |

Issues: #1742 (backend), #1743 (iOS), mirrors #1744 (Android) and #1745 (web), all in "M64 · New Path". Branch A does not carry `-ios` because it touches `packages/supabase`; B, C and D must.

## Global Constraints

- The database is the contract between four clients. Android and web neither send nor read `skin`; nothing in this stack may make them fail or lose a stored skin.
- `complete_pebble` rule, verbatim from the spec: absent or null means keep. Any slug is accepted, no check constraint on values.
- Readers are tolerant: null or an unknown slug draws `classic`.
- Slugs, verbatim: `classic`, `instant`, `old-print`, `tag`, `telegram`, `cassette`. Only `classic` exists after this stack.
- Excerpt: the first 160 characters of the description, cut on a word; null when the description is null or blank. Its whitespace is the six ASCII characters (space, tab, newline, carriage return, form feed, vertical tab), and counting is in code points.
- Two migrations in one PR must not re-emit the same function (the re-emission guard fails). Put every function this stack re-emits in **one** migration file.
- Never widen RLS, never return `user_id`, no new view. `v_moments_full` keeps `security_invoker = true` and its grants.
- Regenerate `packages/supabase/types/database.ts` and commit it; its diff must hold only `pebbles.skin` and `path_moments.excerpt`.
- **Applying the migration to the linked project is the maintainer's call.** Validate first on a native local Postgres if `which postgres` finds one, else by CI's replay on the PR; ask the maintainer before `npm run db:push`. Never Docker.
- iOS: iOS 17 only, `@Observable`, Swift Testing, `os.Logger`, `Color.pebbles` only, no new user-facing strings in this stack except the Debug lab's (Debug strings are verbatim, not catalogued, as the other labs do).
- Parts C and D change no pixel: every reference suite is byte-identical before and after on CI. No `rebaseline-ios-screenshots` label in this stack.
- No refactor beyond what a task names. Data safety: no change (say so in each PR body).
- Each part lints and tests alone. Simulator `iPhone 17 cards`, `-derivedDataPath build/dd-cards`.

## Review Focus

1. **A pebble completed on Android or web after it has a skin**: the skin survives. Pinned by `skinSurvivesForeignEdit` in Task 2.
2. **A payload with `"skin": null`, with no `skin` key, and with an unknown slug**, exactly as each surface produces them: iOS decodes all three and draws `classic`. Pinned by `foreignPayloads` in Task 3.
3. **A description with no space in its first 160 characters, with emoji, with leading whitespace or newlines**: the excerpt never splits a code point; a cut with no space may split a multi-code-point grapheme, identically on both sides; never exceeds 160 characters, never starts or ends with whitespace. Pinned in Task 1's SQL assertions and A2's harness.
4. **A moment with no pebble**: `skin` is absent because the pebble is null; `excerpt` is still returned. Pinned in A2 and B1.
5. **A seeded open** (the held card drawn from the Path's summary before the detail loads): the same model is resolved from the summary and from the detail, so the card never swaps model when the load lands. Pinned by `seedKeepsTheModel` in Task 5.

---

### Task 1 (part A): The migration

**Files:**
- Create: `packages/supabase/supabase/migrations/<timestamp>_pebble_skin.sql` (`npm run db:migration:new --workspace=packages/supabase -- pebble_skin`)
- Modify: `packages/supabase/types/database.ts` (generated)

**Interfaces:**
- Produces: column `public.pebbles.skin text null`; function `private.excerpt(source text, max_chars int) returns text` (immutable, sql or plpgsql); `complete_pebble(payload jsonb)` accepting `skin`; `path_moments()` returning the extra column `excerpt text` (last) and `pebble.skin`; `v_moments_full.pebble.skin`.

- [ ] **Step 1: Read the three current bodies** you will re-emit, whole, and copy them from their latest emission: `complete_pebble` in `20261012090100_moments_split_writers.sql:134`; `path_moments` and `v_moments_full` in `20261208001331_voice_notes_readers.sql`. Grep every migration for `function public.complete_pebble`, `function public.path_moments` and `view public.v_moments_full` to confirm nothing later re-emits them.
- [ ] **Step 2: Write the migration**, in this order:
  1. `alter table public.pebbles add column skin text;` with a column comment: a presentation slug, null means the classic card, readers tolerate unknown values.
  2. `private.excerpt`: trim, collapse runs of whitespace (newlines included) to one space, return null when empty; when longer than `max_chars`, cut at the last space at or before `max_chars` and trim; when there is no space, cut at `max_chars` characters (Postgres `left` counts characters, not bytes).
  3. `create or replace function public.complete_pebble` with the whole body unchanged except: the insert lists `skin` with `payload->>'skin'`; the update sets `skin = case when private.jsonb_has(payload, 'skin') then payload->>'skin' else skin end`. Keep the signature, security, search_path and grants.
  4. `drop function public.path_moments(); create function public.path_moments()` with `excerpt text` as the last return column, `private.excerpt(m.description, 160)`, and `'skin', p.skin` in the pebble object; restate its grants and comment exactly as the latest emission does.
  5. `create or replace view public.v_moments_full` with `'skin', p.skin` after `'updated_at'` in the pebble object; restate `security_invoker`, the revoke, the grant and the comment.
  6. At the end, a `do $$ … $$` block of assertions that raises on failure: `private.excerpt(null, 160) is null`; `private.excerpt('   ', 160) is null`; a 400-character sentence gives a result of at most 160 characters that ends on a whole word; a 300-character string with no space gives exactly 160 characters; `private.excerpt(E'  a\n\nb  ', 160) = 'a b'`.
- [ ] **Step 3: Validate the chain.** With a local Postgres: replay the migrations as `packages/supabase/CLAUDE.md` describes and confirm the `do` block passes. Without one: say so in the report; CI's `schema` job is the replay.
- [ ] **Step 4: Run the re-emission guard locally**: `.github/scripts/check-migration-reemissions.sh origin/main`. Expected: passes.
- [ ] **Step 5: Regenerate the types** per `AGENTS.md` (remote generation needs the migration pushed: stop and ask the maintainer before `db:push`; otherwise apply the diff CI's drift step prints). Expected diff: `pebbles` Row/Insert/Update gain `skin`; `path_moments` Returns gain `excerpt`; nothing else.
- [ ] **Step 6: Commit** — `feat(db): a pebble stores its card model`

### Task 2 (part A): The contract harness

**Files:**
- Modify: `packages/supabase/scripts/verify-moments.ts`

- [ ] **Step 1: Add assertions**, in the file's existing style, each failing with a named message:
  - `skinDefaultsToNull`: a pebble completed without `skin` reads `pebble.skin === null` from `path_moments` and from `v_moments_full`.
  - `skinIsStored`: completing with `skin: "instant"` reads back `"instant"` from both.
  - `skinSurvivesForeignEdit`: a second `complete_pebble` call carrying only the keys Android sends (`moment_id, emotion_id, intensity, positiveness, visibility, domain_ids, soul_ids, collection_ids`) and one carrying `skin: null` both leave `"instant"`.
  - `skinChanges`: a call with only `moment_id` and `skin: "tag"` reads back `"tag"` and changes no other pebble field.
  - `unknownSkinIsAccepted`: `skin: "future-model"` is stored as is.
  - `excerptShape`: a moment with a 400-character description returns an excerpt of at most 160 characters that is a prefix of the whitespace-collapsed description and ends on a word; a moment with no description returns `null`; a moment with no pebble still returns its excerpt.
- [ ] **Step 2: Run** `npm run db:verify:moments --workspace=packages/supabase` once the migration is on the linked project (after the maintainer's go). Expected: all pass. Before that, typecheck only: `npm run lint --workspace=packages/supabase`.
- [ ] **Step 3: Commit** — `test(db): the pebble skin and the path excerpt in the moments harness`

### Task 3 (part B): iOS reads and writes the skin

**Files:**
- Modify: `apps/ios/Pebbles/Features/Path/Models/MomentSummary.swift`, `MomentDetail.swift`, `MomentDetail+Seed.swift`, `MomentSummary` from-detail initialiser (find `MomentSummary(detail:)`)
- Modify: `apps/ios/Pebbles/Features/Complete/CompletePebblePayload.swift` (find it by name)
- Test: `apps/ios/PebblesTests/Moments/PebbleSkinWireTests.swift`, fixtures under `apps/ios/PebblesTests/Fixtures/`

**Interfaces:**
- Produces: `MomentSummary.PebbleSummary.skin: String?`, `MomentSummary.excerpt: String?`, `MomentDetail.Pebble.skin: String?` (all optional, decoded with `decodeIfPresent`, defaulted to nil in memberwise initialisers so existing call sites compile unchanged); `CompletePebblePayload.skin: String?` encoded with `encodeIfPresent` under the key `skin`.

- [ ] **Step 1: Write the failing tests**:
  - `foreignPayloads`: decode, verbatim, a `path_moments` row and a `v_moments_full` row in each of four shapes: no `skin` key and no `excerpt` column (today's production payload, copy one from the existing fixtures), `"skin": null`, `"skin": "instant"`, `"skin": "future-model"`. Expect nil, nil, `"instant"`, `"future-model"`; no throw.
  - `excerptDecodes`: present, null and absent.
  - `noPebbleKeepsExcerpt`: `pebble: null` with an excerpt.
  - `payloadOmitsUntouchedSkin`: a payload with `skin == nil` encodes no `skin` key; with `"tag"` encodes `"skin":"tag"`.
  - `seedCarriesSkin`: `MomentDetail(seed:)` from a summary with a skin has the same skin; `MomentSummary(detail:)` round-trips it.
- [ ] **Step 2: Run, expect failure** (`-only-testing:PebblesTests/PebbleSkinWireTests`).
- [ ] **Step 3: Implement.** The skin stays a raw `String?` on the wire models; resolving it to a model is Task 4's.
- [ ] **Step 4: Run the Moments, Card and Spine logic suites, expect PASS; lint the touched files.**
- [ ] **Step 5: Commit** — `feat(ios): read and write a pebble's card model`

### Task 4 (part C): The contract and the registry

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/MomentObject.swift`, `MomentObjectSnapshot.swift`, `MomentObjects.swift`
- Test: `apps/ios/PebblesTests/Objects/MomentObjectsTests.swift`

**Interfaces:**
- Produces:
  - `struct MomentObjectSnapshot: Hashable` — `name: String?`, `happenedAt: Date`, `hasPhoto: Bool`, `photoPath: String?`, `photoRatio: CGFloat?`, `excerpt: String?`, `hasVoice: Bool`, `intensity: Int`, `positiveness: Int`, `emotion: EmotionRef?`, `glyph: PebbleGlyph?`, `souls: [PathSoul]`; with `init(summary: MomentSummary, ratio: CGFloat?)`. It is built from a summary only, so the Path and the opened page (through `MomentSummary(detail:)`) build the same value.
  - `struct MomentObjectNeeds: Equatable` — `photo: Presence` (`.required`, `.forbidden`, `.either`), `words: Bool`, `voice: Bool`; `func met(by: MomentObjectSnapshot) -> Bool`.
  - `protocol MomentObject: View` — `static var slug: String`, `static var needs: MomentObjectNeeds`, `static func aspect(for: MomentObjectSnapshot) -> CGFloat` (width over height), `init(snapshot: MomentObjectSnapshot, width: CGFloat, context: MomentObjectContext)`.
  - `struct MomentObjectContext` — what today's card needs beyond the snapshot and that is not content: the emotion palette, soul names, soul glyphs, soul order, `namedInFull`, the VoiceOver flag and title focus. Keep it to what `SpineCardFace` takes today.
  - `enum MomentObjects` — `static let all: [any MomentObject.Type]`, `static func resolve(_ slug: String?, for: MomentObjectSnapshot) -> any MomentObject.Type`: nil or unknown → `ClassicObject`; a known slug whose needs are not met → `ClassicObject` in this stack (the proposal replaces this in stack 3; leave a one-line comment saying so).
- A model draws; it holds no state machine, no `Task`, no service. The registry, the flight and the frame registry stay with the hosts.

- [ ] **Step 1: Write the failing tests**: `needsMet` (a table over photo required/forbidden/either × snapshot with and without photo, words, voice); `resolveNil`, `resolveUnknown`, `resolveClassic` (all give `ClassicObject`); `slugsAreUnique`; `snapshotFromSummaryAndDetailMatch` (a fixture detail and its summary give equal snapshots).
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement** the types and an empty registry containing only `ClassicObject` (declared in Task 5; stub it here as a thin wrapper so this task compiles and tests).
- [ ] **Step 4: Run, expect PASS; lint.**
- [ ] **Step 5: Commit** — `feat(ios): the moment object contract`

### Task 5 (part C): Today's card on the contract

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/ClassicObject.swift`
- Modify: `apps/ios/Pebbles/Features/Path/Spine/Feed/SpineCard.swift`, `Features/Path/Card/CardRecto.swift` (each draws the resolved model in place of calling `SpineCardFace` directly)
- Test: `apps/ios/PebblesTests/Objects/ClassicObjectTests.swift`

**Interfaces:**
- Consumes: Task 4's contract; `SpineCardFace` as it is.
- Produces: `struct ClassicObject: MomentObject` with slug `classic`, needs `.either` photo, drawing `SpineCardFace` (and the slip for a photo-less pebble on the opened page) exactly as today. `SpineEntry`, the Path's text line for a photo-less moment, is **not** moved: a photo-less classic moment keeps today's Path entry. Say so in a comment where `SpinePebble` chooses between the two.

- [ ] **Step 1: Write the failing tests**: `seedKeepsTheModel` (the model resolved from a summary equals the one resolved from the detail built from it, for skins nil, `classic` and `future-model`); `classicAspectMatchesCardSizes` (`ClassicObject.aspect` equals what `CardSizes` gives for portrait, square and landscape ratios and for nil).
- [ ] **Step 2: Run, expect failure.**
- [ ] **Step 3: Implement**, keeping every modifier the hosts apply today (frame reporting, hide-while-open, the ratio easing, accessibility) in the hosts.
- [ ] **Step 4: Prove no pixel moved.** Run `-only-testing:PebblesTests/References` on this commit and on its parent (a temporary second worktree, its own derivedDataPath, sequentially) and compare the set of failing tests and the produced images' bytes for the Spine, HeldCard and Path suites. Expected: identical. A difference is a bug to fix, never a re-baseline.
- [ ] **Step 5: Commit** — `feat(ios): today's card through the moment object contract`

### Task 6 (part D): The lab

**Files:**
- Create: `apps/ios/Pebbles/Features/Path/Objects/Debug/MomentObjectLabView.swift`
- Modify: `apps/ios/Pebbles/Features/Profile/Sheets/SettingsSheet.swift` (one row beside the voice machine lab, same Debug gating)

**Interfaces:**
- Consumes: `MomentObjects.all`, `MomentObjectSnapshot`.
- Produces: a Debug screen listing every registered model, each drawn twice (Path width for a mid intensity, and the opened width) over a small set of fixed snapshots: photo portrait, photo landscape, no photo with words, no photo with voice, no photo and nothing; a control for positive, neutral and negative; models whose needs a snapshot does not meet are shown greyed with the reason. Fixed sample data only, no network.

- [ ] **Step 1: Build the screen** following `VoiceMachineLabView` (structure, Debug gating, verbatim strings).
- [ ] **Step 2: Run it on the simulator** and look: `classic` draws at both sizes for every snapshot it accepts, matching the Path and the opened card.
- [ ] **Step 3: Lint; run the full logic suites once.**
- [ ] **Step 4: Commit** — `feat(ios): a lab for moment objects`

### Task 7 (part E): Submit the stack

- [ ] **Step 1:** `gh stack init` with the four branch names in order (commits placed on their own branches as each part is built; never patch a lower part from a higher branch: `gh stack down`, commit, `gh stack rebase --upstack`).
- [ ] **Step 2:** `gh stack submit --auto`, then `gh pr edit` each PR: title from the table, body starting `Resolves #…` (A resolves the backend issue; D resolves the iOS issue; B and C say `Part of #…`), key files, `Data safety: no change`, labels and milestone inherited from the issue after the maintainer confirms. No Kritik finding ids in any body.
- [ ] **Step 3:** After the maintainer's go, `npm run db:push --workspace=packages/supabase`, then `db:verify:moments`, and `db:verify` for the other anon harnesses.
- [ ] **Step 4:** Arkaik: through the `arkaik-mcp` tools, add the `skin` field to the pebble data model node and note the `path_moments` contract change; if the tools are unavailable, say so and stop. Decision log: append one entry, "A pebble's card model is a stored slug; readers tolerate unknown values" (it is a cross-surface contract decision). Drop the build-journal pebble.
- [ ] **Step 5:** Merge is the maintainer's: `gh stack merge --yes --squash` only on their explicit go.
