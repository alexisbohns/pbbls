# Moment objects — handover for a fresh session (2026-12-16)

Surface: **iOS only**. Answer the maintainer in French, plain words; he judges visual work by eye.

## Update 2026-12-17

The seven calls below are **taken, all as recommended**, and one rule changed: a moment with no stored model (an old pebble, a quick moment with no pebble) draws its proposal instead of the classic card. See the spec's "Amended 2026-12-17" note, the decision log entry of that date, and the "Status on 2026-12-17" section at the top of each plan. One more call was taken on 2026-12-18: a bare moment's object flies to its page, which shows it (spec, "How a bare moment opens"); stack 4 needs a part planned for it. The iOS reference gate is retired (#1781), so the label steps below are obsolete.

## Where things stand

| Piece | State |
|---|---|
| Part 1, the opened moment page | merged (#1741, `c5a3f84ec`) |
| Part 2 stack 1, foundations (`pebbles.skin`, wire, contract, lab) | merged (#1746–#1749) |
| Part 2 stack 2, shared forms + five models | merged (#1754–#1759, main `4061bb59f`) |
| Decision log entry (skin = model slug, readers fall back to classic) | merged (#1764, `bade9e7ad`) |
| Part 2 stack 3, choosing the card | **plan drafted, not built** |
| Part 2 stack 4 + part 3, Path without the rail + layout setting | **plan drafted, not built** |

Issues #1742, #1743, #1751 are closed. Migration `20261214120000_pebble_skin.sql` is on the linked project.

## Read, in this order

1. `docs/superpowers/specs/2026-12-14-ios-moment-objects-design.md` — the approved spec, binding.
2. `docs/superpowers/plans/2026-12-14-moment-objects-choosing.md` — stack 3 (start with its "Status on 2026-12-16").
3. `docs/superpowers/plans/2026-12-14-moment-objects-path.md` — stack 4 (same).
4. "From the stack 2 ledger" below — the rulings and deferred minors that still bind. The ledger itself (`.superpowers/sdd/2026-12-14-moment-objects-models/`) is git-ignored scratch and exists only in the worktree `empty-collections-page-design-2003fe`; nothing else in it is needed.

The two plans and this file are committed, so any fresh session sees them. The exploration board the Path plan cites (`apps/ios/build/card-exploration/j/`) is git-ignored and stays out of git by rule; the plan restates the maintainer's calls on it, which is all a builder needs.

## From the stack 2 ledger

Copied from the ledger on 2026-12-16; not re-checked line by line against main.

Rulings that bind later stacks:

- At most 8 reference PNGs per model (photo PNGs weigh about 1 MB each). No per-model held-verso reference: the verso does not depend on the model.
- Markings printed on an object (film edge, instant edges) are pinned left-to-right; text the app writes on the object follows the layout direction.
- Dates on objects follow the app's date locale, never a pinned pattern.
- An object flies on open whenever it is drawn as a card on the Path (a photo, or a non-classic model).
- Grain: fixed seed per kind, five 8-bit alpha tiles (1.25 MiB in all), pre-warmed off the main actor only for the kinds needed; every registered model ends its drawing with `drawingGroup` (a test pins it).
- Memory accepted: about 3–5 MiB per object visible on the Path, about 10 MB transient for the opened object (no scale cap). The Path figure is the one to watch on the device.
- Shared pieces live in `Objects/Forms/` (`objectRaster(room:)`, `ObjectCastShadows`, `ObjectTitle`, `ObjectPeople`, `LaidStone`); a new model uses them, it does not copy a neighbour.
- No underscored SwiftUI API (`environment._colorSchemeContrast` was sent back once).

Deferred minors, still open as far as the ledger says:

- `ObjectPeople`: unnamed souls are dropped before folding, so the count can differ from the classic card's.
- French spacing: closing a sentence can leave a space before the full stop (trim after `dropLast`).
- `loggedUnnamed` static needs a `Mutex` under Swift 6.
- The classic path builds a snapshot, a context and an `AnyView` per body pass of `SpineCard` / `CardRecto`: measure with Instruments in the device pass.
- The 120 pt floor overrides the height cap for very tall models.
- Boxing model fields (−60–80 KB of binary) was judged not worth restructuring five models.
- `LitStoneImage` shifts under RTL on the Spine and the held card (objects pin it LTR inside `LaidStone`); the app ships en/fr only.

## Calls the maintainer has not made yet

Ask these before building the decisions they gate. Each has a recommendation.

Stack 3 (choosing):
1. **"Record another" on the ceremony skips "Sa carte"** — the proposal is already saved. Recommended: yes.
2. **`classic` is offered in the picker**, last, so a user can go back to today's card. Recommended: yes.
3. **From a bare moment's page, the print waits for the reload** after the skin save so the model never swaps mid-print (a short extra wait). Recommended: yes.

Stack 4 (Path):
4. **The week calendar sits beside the Contents tile**, not instead of it (line, calendar, tiles, days). Recommended: yes, judge the overlap on the device.
5. **An empty week draws no calendar.** Recommended: yes.
6. **The rail-less layout becomes the default** when the setting ships (part D); the rail stays available. Recommended: yes — it is what he leaned to.
7. **Measures** of the open layout (column 330, 28 between objects, 40 between days) are a first guess from board j2; he tunes on the device.

Also his, on the five shipped models (device pass): hatched dark stamp vs solid, egg vs faceted highlight, the tag's tilt and the tall no-photo tag, the cassette without duration or photo, the telegram's sans header and "Words" count, the old print's date slashes, night mode.

## Binding rules from this project

- **Weight and battery** (said 2026-12-10 and 2026-12-15): the app must not swell and must not drain. Draw in code, memoise, nothing running at rest, measure size and scroll cost before calling something done.
- A moment is a small assembly: the photo as its own object, the pebble, a third object that never contains the photo, held by a fastener that really fastens. The pebble keeps four signs in any form (shape, colour, glyph, dark or luminous). No ripples or rings; a real stone is never pinned or clipped; dates in mono; handwriting only in Caveat; people by glyphs with names; nothing appears on the object at opening; an instant is a photo.
- No red error colour. `Color.pebbles` only. Exploration boards stay out of git.
- Never merge, push to production or approve CI runs without his explicit go. No Kritik finding ids and no `## Lab Note` in PR bodies. Arkaik only through `arkaik-mcp`.
- Process he chose: one part = one branch = one PR, `gh stack`; multi-part plans run with Opus subagents (subagent-driven development); branch names carry `-ios`.

## Owed, outside stacks 3 and 4

- Device pass on his iPhone for part 1 and the five models (scroll, memory, energy, night). Nothing was verified on a device.
- `PebbleSkinWireTests`: replace the hand-built fixtures with payloads captured from the other surfaces.
- Arkaik: not updated for stacks 1 and 2.
- Deferred minors in the stack 2 ledger (boxing model fields, G5, weak tests, the classic path's per-pass snapshot cost to measure).
- Follow-up issues filed: #1761 (Path stone shifts in right-to-left), #1762 (month recap ignores photo-less moments).

## Tooling facts that cost time last time

- Simulator `iPhone 17 cards` (735E9F3D-0FE1-4AAE-9660-8EAED4EC844D), `-derivedDataPath apps/ios/build/dd-cards`. Never the shared "iPhone 17", never a global DerivedData wipe.
- The worktree has no git identity: commit with `-c user.name=Bohns -c user.email=<last author email on main>`, and export `GIT_COMMITTER_NAME/EMAIL` for rebases.
- CI is Xcode 26.3: type angles as `CGFloat` before `cos`/`sin`/`atan2`; split long mixed arithmetic into typed locals.
- Reference images: record on CI with the label `rebaseline-ios-screenshots`, one PR at a time, bottom-up; re-apply the label after a new push. The bot's commits need his "Approve and run" before tests run on them. Local reference failures are not a signal.
- `gh stack rebase` refuses while untracked files exist: rebase by hand (`git rebase --onto`), then `git push --force-with-lease`.
- Merging a stack: `gh stack merge` left a ghost pending request that blocked everything. What worked: `gh api -X PUT repos/alexisbohns/pbbls/pulls/<n>/merge-async -f merge_method=squash` (merges up to PR n; poll `…/merge-async/<uuid>`). If one PR stays stuck: `gh stack unstack <stack>`, then plain `gh pr merge --squash`.
- After the lower stack is squash-merged, the upper one must be rebased onto main and its bottom PR retargeted (`gh stack unstack`, `gh pr edit --base main`, `gh stack link --base main …`). A push made while a PR shows conflicts runs no CI: push fresh SHAs (`git rebase --force-rebase`).
- `gh` prints "hint:" noise; `gh run watch` can exit early (poll `gh pr checks` instead).

## Suggested next step

Get the seven calls above answered, then build stack 3 with Opus subagents from its plan; stack 4 follows it (both touch `PathView` and `HeldCardPage`).
