# Android moment objects, open Path, day tags and the pebble block — design

**Date:** 2026-12-20 · **Surface:** Android · **Milestone:** M64 · New Path · **Issue:** #1744 (card models; further issues per stack) · **Status:** draft, awaiting the maintainer's approval

**Mirrors, and is bound by:**
- `2026-12-14-ios-moment-objects-design.md` (card models, choosing, the Path without the rail, the layout setting, how a bare moment opens), with its 2026-12-17 and 2026-12-18 amendments;
- `2026-12-19-ios-pebble-block-design.md` (the opened page without a verso, the pebble block);
- PR #1812 and the decision log entry of 2026-12-20 (day tags);
- decision log entries 2026-12-16, 2026-12-17 (proposal fallback), 2026-12-19 (polarity words), 2026-12-20 (day tags).

Those documents say **what** each piece is, looks like and does; this one does not restate them. It says what Android builds, in which order, where Android must differ, and what the builder decides. Where this document is silent, the iOS spec and the iOS code on `main` (as of `d7878e3e7`) are the reference: read the named iOS file for behaviour, copy, edge cases and server calls, then build it the Android way (`apps/android/CLAUDE.md`, "What mirror iOS means here").

## Intent

Between 2026-12-14 and 2026-12-20 iOS changed what a moment is on screen: every moment on the Path is an object wearing a model (instant, old print, tag, telegram, cassette, or the classic card), the Path lost its rail, each day opens with a material tag, and the opened page lost its verso for a page that reads top to bottom and ends on the pebble block (the moulded-pulp "bento": stone, emotion, domains, polarity, intensity). Android still shows the October design: rail, cards, recto/verso.

The maintainer wants Android to catch up to iOS's **final** state, so the two phones are the same product again. Android does not replay iOS's intermediate states (the "page nue" with a turn control, the classic fallback, the old print landing verso up): it goes straight to what iOS ships today.

"The bento" in the request is read as the pebble block (the hub "Le bloc galet" called its variants bentos). It is not the Home quick actions' bento layout (`HomeShortcutsLayout.BENTO`), which is untouched.

## Goals

1. **Stack 1 — Objects.** Android reads `skin` and `excerpt`, resolves a moment's model with iOS's exact rules, and draws the six models (classic + five) in Compose, one drawing at Path size and opened size. Visible in a debug lab only.
2. **Stack 2 — Choosing.** A completion saves its proposal; "Sa carte" lets the user pick another model; "Change card" in the opened page's menu does the same later.
3. **Stack 3 — The open Path.** The Path without the rail (default) with the week calendar, the rail kept as a setting, every moment drawn as its object, a bare moment's object flying to its page, the pebble's mark printed onto it at completion, and the day tags in four materials with their setting.
4. **Stack 4 — The opened page.** No verso, no turn; the date in the header; sharing, note, voice, collections, then the pebble block, filled for a pebble and empty on a bare moment; polarity renamed positive / neutral / negative on all of Android.

## Non-goals

- Any schema, RPC or migration. `pebbles.skin`, `path_moments.excerpt` and `v_moments_full.pebble.skin` are live in production since 2026-12-14 (`20261214120000_pebble_skin.sql`).
- The stone ceremony (#1692). It stays its own issue.
- Web (#1745 and its own follow-ups).
- Anything iOS does not have: no Android-only model, no extra setting, no passe-partout layout.
- The Home quick actions' bento, the month sheet's `DayView`, the cairn strip (`PathStrip`).
- Editing a pebble from the block, a secondary emotion, the "meta" sheet (iOS non-goals too).

## Anti-goals

- **A look that differs between the two phones for the same moment.** The proposal, the resolve rules and the excerpt cut must give iOS's answer on every input. A pebble resolved `instant` on iOS and `tag` on Android is a regression.
- An object whose Path form and opened form are two drawings, or which grows a part at opening.
- A model that holds state or logic: it draws a snapshot.
- Weight or battery cost: anything animating at rest, per-frame shaders or blurs on the Path, a raster per object that is rebuilt on every scroll frame.
- Android writing a `skin` the registry does not hold (slugs come from the registry, never literals).
- Red anywhere (errors stay orange).

## The one place Android cannot mirror: "Sa carte" (decided 2026-12-20)

On iOS, "Sa carte" follows the stone ceremony. Android has no ceremony (#1692 open). **The maintainer picked: right after the success step.** Concretely:

- The Complete flow's success step (`RecordRicherStep`, `CompleteFlowScreen.kt`) keeps its two actions. **Done** leads to "Sa carte" as a further phase of the success step (no progress dot, no way back into the questions), then the flow lands on the moment's opened page (the route a quick save already uses). **Record another** skips "Sa carte": the proposal is already saved.
- Everything else follows iOS: shown on every completion (from capture or from a bare moment's page), never on edit, not part of a Complete draft, the proposal large with the allowed models in a row, one button "C'est bon", a different choice saved by a second `complete_pebble` carrying only `moment_id` and `skin`, keeping the proposal saves nothing more, a failure keeps the screen with a retry.
- *Builder's call:* closing the flow with ✕ on the success step or on "Sa carte" closes it as today, with the proposal kept (already saved). "Lands on the object" opens the moment's page through the same navigation a quick save uses, whatever screen the flow started from.
- When #1692 lands, "Sa carte" moves behind the ceremony as on iOS; that is #1692's job, not this one's.

## Approaches considered

- **A. Four stacks in iOS's order: objects → choosing → open Path → opened page (picked).** Each stack lands something the maintainer can judge on the Pixel 8, and each builds on what the previous one drew. The opened page comes last because it shows the object the first three stacks make.
- **B. The opened page first.** The pebble block does not need the models, and the verso's removal is self-contained. Rejected: the page would show the classic card until stack 1, and MarkPrint (stack 3) would land on a page that changes again a stack later; iOS's order was judged on the device and holds.
- **C. One release.** Rejected for the same reason as on iOS: nothing reaches the phone for weeks.

For drawing the models: **Compose `DrawScope` and Compose layout, value for value from the iOS models, with grain as small generated alpha tiles** (picked; the same call the magnéto made, decision log 2026-12-17). Bundled bitmaps per model were rejected (weight, no night variant, no scaling); stock Material components cannot draw a kraft tag.

## Where Android differs on purpose

Each is recorded in the decision log entry this work adds, and added to the divergence table in `apps/android/CLAUDE.md` in the same PR as the code it describes.

| Difference | Why |
|---|---|
| "Sa carte" after the success step, not after a ceremony | Android has no ceremony (#1692) |
| The object lab is a debug-only launcher activity (`app/src/debug/`, like `SpineLabActivity`), not a Settings row | Android's existing convention for labs |
| The models, the day tags and the pebble block are hand-drawn in Compose, not stock Material 3 | They are objects, not controls (the magnéto's exception, widened to these objects). Controls around them (Settings rows, the picker's button, menus, dialogs) stay stock Material 3 |
| The header is a Material 3 top app bar with the date as its title, back and ⋯ as icon buttons | iOS's two Liquid Glass buttons have no Android equivalent; platform-native chrome |

Anything else that differs is drift.

## Stack 1 — Objects (#1744)

**Reading.** `PathMoment` decodes `excerpt` and `pebble.skin`; `MomentDetail` adds `skin` to the pebble it reads from `v_moments_full` (extend `MomentReadService.COLUMNS` only if the pebble embed does not already carry it). Both nullable, both tolerant: absent, null or an unknown string never fails a decode. Android never sends `skin` in this stack, so an Android edit keeps the stored value (`explicitNulls = false` already guarantees it; a test pins it).

**Excerpt.** Android needs the cut locally for the Complete flow's snapshot (a moment just recorded has no server excerpt yet). It is a port of `MomentExcerpt.swift`, identical to SQL `private.excerpt`: six ASCII whitespace characters only, counted in code points, cut on a word, 160. Tested against the iOS table.

**Resolve and proposal.** Ports of `MomentObjects.resolve` and `MomentObjectProposal`, tested as tables **with the iOS cases verbatim**. Rules (spec 2026-12-14, amended 2026-12-17): a stored known slug whose needs are met draws itself (`classic` included); null, unknown, or needs not met draws the proposal for current content, never saved; a moment with no pebble draws its proposal without the pebble's mark. On read paths domains are unknown, so a photo reads `instant`.

**Foreign payloads.** Decode tests use `path_moments` and `v_moments_full` payloads produced by iOS and by the server, verbatim, including `skin: null`, an absent key, an unknown slug (`"postcard"`) and each known slug (standing rule: test a shared shape against the other surfaces' real payloads).

**Contract.** A model is: slug, needs (photo required / forbidden / either; words; voice), natural aspect for a snapshot and photo ratio, one composable drawing a snapshot at a width. The snapshot carries what iOS's `MomentObjectSnapshot` carries. Photo ratio as the Path already does it (probed, cached, a pending square, then settle). First photo only.

**Shared forms** (port of `Objects/Forms/`): the ink stamp and the postmark built from the pebble's silhouette, the laid stone (the real stone, its own shadow, no ripples), the object's title, people (glyphs + names), dates in the app's date locale, grain, the cast shadow. A model uses them; it never copies a neighbour.

**The models.** `classic` (today's `SpineCard`/`CardRecto` face moved onto the contract, no visible change), then `instant`, `old-print`, `tag`, `telegram`, `cassette`, one part each, drawn from the iOS model of the same name, paper and night.

**Lab.** A debug-only activity showing every model against fixture snapshots (photo ratios portrait, square, landscape; with and without words, voice, people; paper and night; font scale 1 and 2).

## Stack 2 — Choosing

- `PebbleCompletePayload` gains an optional `skin`; the Complete flow sends the proposal (with the pebble's domains, so `old-print` and the domain `tag` can come out) when the pebble has none yet (port of `CompleteSkin.swift`).
- The picker (port of `MomentCardPicker` / `CardChoiceModel`): the moment large in the proposed model, the allowed models in a row to swipe or tap, `classic` last, "C'est bon". Placement: see "Sa carte" above.
- "Change card" in the opened page's ⋯ menu for a pebble (not a bare moment), same picker, same second call.
- From a bare moment's page, the print (stack 3) waits for the skin save's reload so the model never swaps mid-print.

## Stack 3 — The open Path and the day tags

- **Layout setting.** `SettingsStore` key `path.layout`, values `rail` / `open`, default **open** (as iOS). A new "Path" section in Settings (`SettingsContent.kt`) with "Layout" (stock Material 3 list items, per the platform-native chrome rule), and "Day labels" shown only when the layout is open.
- **The rail layout** keeps today's Spine, with each moment drawn as its object in the rail's column (iOS board j1 behaviour, `SpineSlot`).
- **The open layout** (port of `SpineObjectRow`, `DayLine`, `WeekCalendar`/`WeekCalendarView`): no rail, no stones on a line, no leaders; each day opens with its tag; objects centred in the full column, straight; the week calendar as the first row of each week page, beside the Contents tile, none for an empty week; tapping a day scrolls to it. Measures start from iOS's (column 330, 28 between objects, 40 between days).
- **Every moment is an object**, including bare moments (their proposal, unsealed). The text line (`SpineEntry`) is drawn only for a stored `classic` with no photo.
- **Opening.** The frame registry, hide-while-open and the flight (`CardFlight`, `SharedCard`) keep their contract with the object's frame as the source. A bare moment's object flies to its page, which shows it at the top.
- **MarkPrint** replaces `CardCompletion`'s print: at the end of a completion from a bare page, the pebble's mark lands on the object in the model chosen, recto up (1.2 s; Reduce Motion / animator scale 0 cuts to the end state). The old print and its verso-up landing go.
- **Day tags** (port of `Spine/DayTag/`): `SettingsStore` key `path.dayTag.style`, values `embossed` / `typed` / `corners` / `masking`, default `embossed`. Embossed label tape (Space Mono Bold), typed strip (Courier Prime), handwritten card in photo corners (Caveat, already bundled), torn masking tape (Reenie Beanie, already bundled). Tilt, drift, cuts and tears derived from the date, never random; rotation zero at large font scales; one cached drawing per tag. TalkBack reads the long date as a heading, with "still" for an empty day, and nothing written for it. Space Mono Bold and Courier Prime ship as the same Latin subsets iOS ships (copy the iOS `.ttf` files), with their OFL licences added to the app's licence list.

## Stack 4 — The opened page and the pebble block

- **Polarity words first** (own part): Positive / Neutral / Negative, « Positif / Neutre / Négatif », everywhere Android names a polarity (picker options, headline, help line, the firsts sheet, TalkBack descriptions). Stored values, enum names and the stones' material words (gem, lava stone…) do not change. Strings mirror iOS's `Valence.swift` and catalogue entries (en + fr).
- **The page**, top to bottom (iOS `HeldCardPage` order): header with the date and time centred in the locale's format, back and ⋯ (Share for a public pebble moves into ⋯); the object, unturnable; sharing row (glyph + grade in small caps, no sentence, TalkBack reads label + explanation; none on a bare moment); note; voice (`CardPageVoice`, as today); collections as one flat line of marks + names; the pebble block.
- **The pebble block** exactly as the iOS spec's "The pebble block" and `Card/Block/`: two equal columns, the stone in its hollow (left, two rows tall, no label), Émotion, Domaines (wax seals in hollows, names under each, three at most), bottom band Polarité | Intensité with the three curves and the three figures (`CairnMark`/`DolmenMark` family, `drawFlatStone`), one grammar (small-caps label, Ysabeau italic lowercase value), one emotion ink checked at 4.5:1 on the pulp, light and dark pulp. Each cell one TalkBack node reading label + value; the box grows with font scale, never truncates. Pulp, hollows and seals drawn once and cached (seals per domain).
- **Bare moment:** the same box empty with its questions (« laquelle ? », « lesquels ? », « quel sens ? », « de quand ? », « Une pierre »), the "Make it a pebble" button under it (with D14's "Continue" / "You started this" / "Add a few words" kept as on iOS), the whole empty box tappable to the same flow. "Not a pebble yet" goes.
- **When a completion lands:** MarkPrint, then the empty box crossfades into the filled one; TalkBack focus moves to the block and announces "Your pebble".
- **What leaves:** the verso and the turn (`CardVerso`, `CardTurn`, `FaceMiniature`, `CardFooter`, the face plumbing in the held-card request and `CardFlight`), `CollectionBand`, `ValenceLockup`, after confirming each has no other caller. A stone press on the Path opens the page like any press. `DomainPostmark` stays if the postmark form uses it.

## Constraints

- Android conventions throughout: Hilt, a ViewModel per screen, Navigation 3, `SettingsStore` (DataStore) for both new settings, `core/` vs `features/` (Konsist): shared drawing pieces that more than one feature reads go in `core/ui/`, Path-only ones under `features/path/`.
- Strings in `values/` and `values-fr/`, copied from iOS's catalogue wording.
- Dark theme for every object, tag and the pulp; font scale up to 200 %; TalkBack (each object one node with a full label); RTL mirrors as iOS does (printed markings pinned LTR, app text follows the layout direction).
- Weight and battery: nothing animates at rest; each object, tag and seal drawn once and reused (`drawWithCache` / a recorded `GraphicsLayer`); grain tiles generated once per kind and only for the kinds on screen. Measure a dense week's scroll (JankStats or Macrobenchmark) and the APK size delta before stack 3 is called done.
- Each part lints (`ktlint`, Android Lint), passes the unit and Robolectric suite, and builds alone (`npm run lint|test|build --workspace=@pbbls/android`, `ANDROID_HOME` exported).
- Renders are on demand (`src/screenshotTest/`, `android-renders.yml`), not a gate; add render previews for each model, the tags and the block (paper and night, en and fr, large font), as iOS did.
- Data safety: no change in any stack (a presentation choice on content already collected); each PR says so.
- Arkaik: acceptances and views for Android move to `development` when each stack starts; card-model nodes do not exist yet on the map and are created with the first stack (`metadata.product: app`).

## Proof

- Table tests: resolve, proposal, excerpt, with the iOS cases verbatim; decode tests on foreign payloads; the payload test that an edit sends no `skin` and a completion sends the registry's slug.
- Robolectric tests for the picker's flow (Done → Sa carte → landing; Record another skips it; retry on failure), the settings, the open Path's scroll-to-day, the page order and the block's TalkBack labels.
- Device pass on the Pixel 8, each stack, side by side with the iOS app on the iPhone 15 and the boards (memory: a device pass means against the mock), in French, at large font, in dark.

## Left to the builder

- How each stack splits into parts (start from the iOS PR boundaries: #1746–#1749, #1754–#1759, #1790–#1794, #1797–#1802, #1806–#1810, #1812), within "one part = one reviewable unit".
- How the classic face moves onto the contract without a visible change.
- Texture technique per material, raster caching, and the silhouette source for the stamp and the postmark (Android's `LitStone` and `PebbleStone` geometry).
- Exact measures, timing of the page blocks' fade against the flight, and the week calendar's scroll mechanics.
- Package and type names, within the `core/` / `features/` split.
- Whether `DomainPostmark` becomes iOS's `PostmarkRing` or stays as is.

## Decisions taken with the maintainer (2026-12-20)

- Android mirrors iOS's final state: objects, day tags, the opened page, the pebble block.
- "Sa carte" comes after the success step (option A), not after a ceremony.
- Four stacks in iOS's order; polarity renamed on Android as part of stack 4 (proposed with the question; confirmed by approving this document).
