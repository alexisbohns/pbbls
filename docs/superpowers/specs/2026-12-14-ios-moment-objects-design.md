# iOS moment objects — design

**Date:** 2026-12-14 · **Surface:** iOS first (Android and web mirror later) · **Builds on:** `2026-10-20-ios-pebble-card-design.md` (the held card), `2026-12-10-ios-voice-recorder-skins-design.md` (the skin contract idea)

## Intent

Today a moment's card changes when it opens: a leaf "unfolds" under a dashed score with the full date and the note, a footer appears with the privacy and the turn button, and a voice shows as a small chip that opens a sheet. The maintainer finds that unnatural. **The object on the Path and the object opened must be the same object, only larger.** Everything else (the note, the privacy, the voice) is separate and lives on the page below it, reached by scrolling. The magnéto is shown as itself.

Second, next to the magnéto the cards look poor, and moments without a photo look worst (on the Path they are a line of text, not an object). A moment should be able to wear a **model**, the way the voice has a machine: an instant print, an old print, a tag, a telegram, a cassette. The app proposes one; the user can change it right after making the pebble.

**Amended 2026-12-17** (the maintainer, after stacks 1 and 2 shipped with the models visible only in the lab): **a moment with no stored model is drawn as the proposal for its content**, not as the classic card. Old pebbles and quick moments (no pebble) become objects without anyone choosing; the proposal is drawn, never saved, until the owner picks. The "Sa carte" screen after the ceremony stays. The seven open calls of the 2026-12-16 handover are taken as recommended. Changed lines below say "amended 2026-12-17"; the decision log entry of the same date supersedes the classic fallback of 2026-12-16.

Three rounds of boards (git-ignored, `apps/ios/build/card-exploration/`, hosted hub in the maintainer's account) settled the ideas below. Open the boards before drawing anything: tabs J (Path), K (opened moment), L (reworks) are the latest word; earlier tabs hold the first drawings of each model.

## What was learned (rules, not suggestions)

- **A moment is a small assembly**: the photo (an object of its own), the pebble, and sometimes a third object (tag, ticket, card) that never contains the photo. Without a photo, the third object and the pebble remain.
- **The pebble keeps four signs in any form**: its shape (rough, soft, faceted), its colour, its symbol (the glyph), and its dark or luminous side (negative or positive). An ink stamp, a postmark, a wax seal or a sticker is a valid pebble if all four read. A real stone is never pinned, clipped or stuck on paper.
- **No ripples.** The rings around a stone are not part of it. A real stone is drawn with its own shadow only.
- **Fasteners really fasten.** A string is knotted, a clip grips both sheets. No rubber band; tape only fixes a photo to the ground.
- **Type**: dates in mono; handwriting only in Caveat (the app's own hand), sparingly; people shown by their glyphs with their names.
- **Nothing appears on the object at opening.** A model may carry a few lines of the note from the Path on; the full note is on the page below.
- An instant is a photo: no photo, no instant.

## Goals

1. **Part 1 — the opened page.** The opened card is the Path card scaled up, with nothing added. Below it, printed straight on the page ("page nue", board k4): the full date and the turn control, the note, the magnéto, the privacy.
2. **Part 2 — five models and a Path without the rail.** Each model is one drawing used at Path size and at opened size. A week opens with a mini calendar of its seven days. The user picks a model at the end of the Complete flow; the app proposes one.
3. **Part 3 — the Path layout as a setting**: with the rail, or without.

Each part ships alone and is checked on the maintainer's iPhone before the next starts.

## Non-goals

- No Android or web work. They must keep working unchanged; mirrors get their own issues.
- No new data about the user: no place, no stations. The ticket, postcard and envelope models wait for a place feature.
- The other approved objects (album page, passe-partout, bookmark, time card, aerogramme, pass…) are later additions, each drawing code only.
- No redesign of the verso's content, of the Complete questions, of the stone ceremony, or of the cairn strip above the pager (`PathStrip`).
- No "collection of objects that matter" feature (an idea the specimen box raised; kept apart).

## Anti-goals

- An object that grows a part when opened, or a model whose Path form and opened form are two drawings.
- A model that carries logic or state. A model draws a snapshot.
- A pebble form that loses one of the four signs.
- A moment that becomes unreadable on Android or the web, or loses its look when edited there.
- ~~Existing moments changing appearance without the user asking.~~ Dropped 2026-12-17: the maintainer wants the cards gone from the Path, so a moment with no stored model wears its proposal. What stays an anti-goal: a stored choice being overridden, and a look that shifts while the content has not changed.

## Approaches considered

- **A. One big release**: models, page and Path together. Rejected: nothing reaches the phone for weeks, and the page fix does not need the models.
- **B. Models first, page later.** Rejected: the original complaint (the unfolding) stays live longest.
- **C. Page first, then models with the rail-less Path, then the layout setting.** Picked by the maintainer: the smallest part fixes the first complaint, and each later part is judged on the device rather than on a board.

For the models themselves: a per-pebble stored slug with a drawing contract (picked), against a per-user "theme" (rejected: he wants the model to follow the kind of moment) and against a model derived on the fly from the domain with nothing stored (rejected: the user must be able to choose, and a derived look would shift when a domain changes).

## Part 1 — the opened page

**The object.** `PebbleCard` loses what opening adds: the recto no longer shows `CardLeaf` (dashed score, dateline, words), and the shell no longer holds `CardFooter`. The recto is the Spine card face at held width, exactly the Path card scaled (`u = width / 70`). A photo-less pebble keeps today's `CardSlip` face until part 2 gives it a model. The card still turns: by drag as today, and by the control below. At rest on the recto the card hugs its face, as on the Path; its height eases to the verso's during the turn (corrected 2026-12-14: the first draft kept the old sizing, which left a blank area under the recto).

**The page below, top to bottom**, at the card's width, printed on the page ground with no container, hairline rules between blocks (board k4):

1. **Date row**: the full dateline (mono), leading; the turn control, trailing ("Retourner", naming the face not in front, as today's footer does). It is the VoiceOver turn.
2. **The note**: the full words, body type. Absent when empty.
3. **The voice**: the magnéto itself in its listening state, inline, at its natural size scaled to the column (the existing host and skin; no chip, no sheet). Absent without a voice. It stays whichever face is up. Every way out of the page still stops playback.
4. **Privacy**: glyph, grade, sentence, as the footer reads today.

The blocks belong to the page, not to the card: they do not fly with it. They fade in with the page chrome at the end of the open and out at the start of the close.

**Bare moment** (no pebble): the page is already "title, photo, voice, words, place". One change: the voice row becomes the inline magnéto. Nothing else moves.

**The print** (a completion printing its card into the bare page) keeps working; the footer's print phase goes with the footer. The page blocks appear when the print ends.

**Cleanup in the same part**: `CardLeaf`, `CardFooter`'s in-shell use, `MomentVoiceRow`/`VoiceChip` and the listening sheet lose their last callers on this page. Delete only what has no caller left anywhere.

**Proof**: the held-card reference suites are re-baselined (recto, verso, turn, bare); a new reference of the whole page with and without note, voice, photo, in both schemes; the turn, the print and the flight are checked on the simulator and the device, with VoiceOver order: title, card content, date, turn, note, voice, privacy.

## Part 2 — models

### The stored choice

- New nullable column on `pebbles`: `skin text`. A slug. Null means "classic", today's card.
- `complete_pebble` accepts a `skin` key under the existing rule: absent or null means keep. Any slug is accepted (no check constraint), so adding a model never needs a migration.
- `path_moments` and `v_moments_full` return it. `path_moments` also returns `excerpt`: the first 160 characters of the description, cut on a word, so a model can carry a few lines on the Path.
- **Readers are tolerant**, never an error. *Amended 2026-12-17:* null, or an unknown slug (a model from a newer build), draws **the proposal for the moment's current content** (rules 1–4 below with no domains, since readers do not know them), without saving it. A stored `classic` draws `classic`: it is a choice. A known slug whose needs the moment no longer meets (its photo or voice was removed, a photo was added to a telegram) draws as the proposal for the moment's current content, without saving it; the user changed the moment, so the change of look is theirs.
- Android and web neither send nor read the key, so an edit there keeps the skin. Existing pebbles stay null in the database; on iOS they draw their proposal (amended 2026-12-17). A moment with no pebble has no `skin` to store: it always draws its proposal, without the pebble's mark (no stamp, no stone, no postmark), since there is no pebble yet.
- Run the contract harnesses; add `skin` and `excerpt` to the payload fixtures. `purge_account` is untouched (no new table). Data safety: no change (a presentation choice on content already collected); say so in the PR.

### The contract

A model is drawing code only, like a voice machine skin:

- a stable slug (`classic`, `instant`, `old-print`, `tag`, `telegram`, `cassette`);
- what it needs: photo required, photo forbidden, or either; whether it needs words or a voice;
- one view built from a snapshot (name, date, people with glyphs, emotion, the pebble's four signs and palette, the photo and its ratio, the excerpt, whether a voice exists) at a given width. **The same view draws the Path size and the opened size**, by scale. That is what makes the flight a pure scale and guarantees "the same object";
- its natural aspect for a given snapshot and photo ratio. The ratio comes as today: probed and cached (`SnapAspectCache`), a pending square until known, then an eased settle. No new payload field;
- a moment with several photos gives its first one to the model, as today's card does;
- its back: every model turns to the existing verso content in part 2 (one shared back, sized to the model). A model-specific back is a later option.

The pebble forms (ink stamp, postmark, drawn stone without rings) are shared pieces, not owned by one model. They are drawn from the pebble's shape, palette and glyph; the builder decides how to get the silhouette from the existing stone drawing.

### The five models (boards named are the reference)

| Slug | Needs | What it is | Pebble form | Board |
|---|---|---|---|---|
| `instant` | photo | instant print; title in Caveat in the margin, date in mono, people's glyphs | ink stamp at the pebble's silhouette, in the margin's corner | l1, first take |
| `old-print` | photo | old print in a black frame, mono caption | ink stamp | g6 |
| `tag` | either | kraft tag knotted by a string; with a photo, the model draws one assembly, the print and the tag tied by the string (the photo appears once, in the print), and its aspect is the assembly's | drawn stone, no rings, on the tag | f2 |
| `telegram` | no photo, words | telegram form; the excerpt in strips | postmark | h7, k2 |
| `cassette` | voice | rehearsal cassette, title on the label | the label's mark | i5, k3 |

`classic` stays as the sixth: today's card, and today's Path entry for a photo-less moment.

### The proposal

A pure function on iOS, tested as a table. Content first, then the domains (a pebble's domains are an unordered set, so the rule reads "any of", and the `old-print` set is checked before the `tag` set):

1. voice and no photo → `cassette`
2. no photo, words → `telegram`
3. no photo, no words → `tag`
4. photo: `old-print` when any domain is family, identity or spirituality; else `tag` when any is travel, hobbies or fitness; else `instant`.

Collections do not weigh in yet. On read paths (the Path, the held card, a moment with no stored model) the domains are unknown, so a photo reads as `instant`; `old-print` and the domain `tag` only come to new pebbles, through the saved proposal. The picker only offers models whose needs the moment meets; the proposal is always one of them.

**The proposal is saved, so it is stable.** The Complete flow's `complete_pebble` call sends the proposal as `skin` when the pebble has none yet. From then on the look only changes when the user picks another model or removes what the model needs. A pebble made on Android or the web, or before this ships, has none and stays classic until its owner chooses.

### Choosing

A new last screen in the Complete flow, **after the stone ceremony's second act**, as a further phase of the success step (no progress dot, no way back into the questions): "Sa carte". It appears on every completion, whether the flow came from capture or from a bare moment's page, except after "Record another" on the ceremony (the proposal is already saved). A quick save makes a moment with no pebble: it has no stored model and no picker, and draws its proposal, unsealed; its card is chosen when it becomes a pebble. Editing a pebble does not show it, and the choice is not part of a Complete draft. It shows the moment in the proposed model, large, with the allowed models as a row to swipe or tap; one button, "C'est bon". A different choice is saved with a second `complete_pebble` call carrying only `moment_id` and `skin`; keeping the proposal saves nothing more. A failure keeps the screen with a retry.

After it, **the flow lands on the object**: it dismisses and opens the moment's held card on the Path (the route a quick save already uses). The same picker is reachable later from the held card's menu ("Changer de carte"), which is how an existing pebble gets a stored model. `classic` is offered in the row, last, so a user can go back to today's card. From a bare moment's page, the print waits for the skin save's reload, so the model never swaps mid-print.

### The Path without the rail

- The 1 pt line, the stones on it and the leaders go. A day opens with a label line (weekday, day number, in the Spine's label type); its objects follow, centred in the full column with the page margins. Objects sit straight, no tilt.
- ~~A moment with no pebble keeps today's entry drawing, in the full column.~~ Amended 2026-12-17: a moment with no pebble is an object too, drawn as its proposal without the pebble's mark. Every moment on the Path is therefore an object; the text line (`SpineEntry`) is only drawn for a stored `classic` with no photo. How a bare moment opens: see "How a bare moment opens" below (its object flies to its page).
- **Week calendar** (calls taken 2026-12-17: beside the Contents tile, not instead of it; an empty week draws none): the first row of each week page. Seven columns: the day's stone (flat form, the day's most intense pebble; a small count when the day holds more), weekday initial, day number. An empty day shows a dotted outline. Tapping a day scrolls to it. It replaces nothing above the pager.
- The frame registry, the hide-while-open rule and the flight keep their contract; the source rect is the object's frame.
- Until part 3, the rail-less layout is the only one; part 2 does not budget a second layout. If it disappoints on the device, that is a new decision with the maintainer (the likely answer being the models on today's rail, board j1), not a silent fallback.

**Proof**: reference images per model × (photo ratios portrait, square, landscape where it takes a photo) × two schemes × Path and opened size; the proposal table; the tolerant decode of null and unknown slugs against payloads produced by Android and web; the feed references re-baselined; a device pass against the boards, side by side.

## Part 3 — the layout setting

A per-device preference `path.layout` in Settings, next to the other Path and Home choices: "Avec le rail" or "Sans rail", default without (confirmed 2026-12-17). With the rail, objects sit in the rail's column as on board j1. A third value, passe-partout frames (board j3), is added only if the maintainer still wants it once the models are on the device: a frame around an object that is already an object may not hold.

## How a bare moment opens (decided 2026-12-18: the second way)

A moment with no pebble is now an object on the Path, but its page (part 1, "Bare moment") held no object. Two ways were weighed; **the maintainer picked the second** (the bare page shows its object, which flies to it):

- **Push, as today.** The object on the Path opens the bare page with the usual push; no flight. Smallest change; breaks "the opened object is the Path object" for bare moments only.
- **The bare page shows its object.** The unsealed object sits at the top of the bare page, the Path object flies to it, the page blocks follow as for a pebble (no turn: there is no verso). The print of a completion becomes the pebble's mark landing on the object, in the model chosen on "Sa carte". One page shape for every moment; more work in stack 4.

## Constraints

- iOS 17, `@Observable`, Swift Testing, colours through `Color.pebbles` only, strings in the catalog in English and French, `os.Logger` on every failure path.
- Realistic materials are drawn in code or as small bundled textures; watch the app's weight and the feed's scroll cost (rasterise an object at rest; the flight already rasterises).
- Dark scheme: every model has a night rendering; a board exists only for paper, so night is drawn by the builder and approved on the device.
- Reduce Motion, Dynamic Type on the page blocks (the objects scale as pictures and carry a full VoiceOver label), right-to-left.
- Part 2 is a stack: the migration and readers first, then the contract with `classic` moved onto it (no visible change), then one model per part, then the picker, then the Path. Each part lints and tests alone.

## Left to the builder

- How the page blocks time their fade against the flight; the exact spacing and type roles.
- The silhouette source for the stamp and postmark forms.
- Texture technique per material, and whether a model caches a raster.
- The week calendar's exact measures and the scroll-to-day mechanics. Start from column 330, 28 between objects, 40 between days (confirmed 2026-12-17 as a first guess; the maintainer tunes on the device).
- **Weight, amended 2026-12-17:** with every moment an object, a week of the Path holds more rasters than the 2026-12-15 budget assumed (3–5 MiB per visible object). Measure a dense week on the device before calling stack 4 done; grain tiles are pre-warmed for the proposals' kinds too.
- File layout under `Features/Path/` and the names of the contract's types.

## Later, each its own small project

Ticket, postcard, envelope (need a place); user-positioned text and stamp on the full-view postcard; model-specific backs; collections weighing on the proposal; the Android and web mirrors; the remaining approved objects.
