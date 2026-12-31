# The cover, the band, the patch and the tongue — design

**Date:** 2026-12-29 · **Status:** approved by the maintainer on 2026-12-29 · **Plan of part 1:** `docs/superpowers/plans/2026-12-29-cloth-engine.md` · **Plan of part 2:** `docs/superpowers/plans/2026-12-30-wrap-cover.md` · **Plan of part 3:** `docs/superpowers/plans/2026-12-30-pebble-band.md` · **Surface:** database, then iOS. Android follows from its own plan. The web keeps what it draws today.
**Boards:** https://claude.ai/artifact/BYuCHzQKjnKVt3QukUAUfR (private), 12 pages. The latest word is on "Un seul sable" (the sand) and "La bande du pebble" (everything in cloth; its last row is the bare cover).
**Decisions and rejected paths:** the logbook, https://claude.ai/artifact/4ae8zfm3HpozfoiaeNWWAH (private).

## Intent

The month's cover should be a more beautiful object, and it shows its people twice: as bare glyphs in the ring, then by name below. Looking for a better way to show them gave a rule for the whole app:

- **Moments are stone. People are thread.** Thread says link and relation.
- **A person the user noted is embroidered** on a band of cotton. The band wraps something: the month's card, or a moment's object.
- **A person who is also a connection brings their own patch**, sewn on the band over the place where they would have been embroidered.

## Decided by the maintainer

**The cover**
- The stones form a ring in raked sand, white on white. The sand between the stones is one very faint ring that stops against each stone's own furrows.
- People appear once, outside the ring, most present first.
- Lines that add nothing go: "avec", the summary ("twenty-four pebbles, six people") and the colophon ("printed in joy…").
- The deck's margin belongs on the inner pages, and probably not on the cover.

**The band**
- Cotton. Day: cream with blue thread. Night: charcoal with ivory thread.
- On an opened pebble it scrolls when the people do not all fit.
- First names are embroidered on it, in upright letters set slightly tight.
- The object keeps its printed names for now, because it must look the same as on the Path, where the band never shows.
- Nothing starts from a glyph and nothing touches it. Users' drawings cannot be predicted.
- Embroidery always needs a surface that wraps something.

**The patch**

| Part | How it is obtained |
|---|---|
| Stitching: cut piece, border, inner line, embroidered ground | The current Ripples level. It goes up and down with it |
| Ground: soft rays (default), plain, chevrons, waves | Free choice |
| Colours | Karma. Karma is never sold |
| Scallop, one or two tones | A thank-you to supporters, in the colours they like |

**The profile**
- The patch is sewn on a tongue of cloth hanging from the top of the screen. The user picks its end: round or split.
- No pack of wraps behind it for now, and no band of people: they already have their own tab.

**Who sees the patch**
- Everyone the user is connected to, and anyone when the profile is public.

## Goals

1. The new cover and its band, day and night.
2. The band on an opened pebble.
3. The patch, on the profile's tongue and on the bands.
4. Every picture is drawn once and kept. Nothing runs at rest.

## Non-goals

- Karma prices. The whole scale, what is earned and what things cost, is reviewed on its own.
- Linking a person to a connection on iOS: its own session, from #1914.
- The glyph builder, free drawing for supporters, and donations. Each has its own iteration.
- The red seal for collections.
- "For You" colours on Android. To be looked at with Android.
- Any change on the Path, to the objects, or to the stones.
- The web, apart from the patch on a public profile. Public links to a moment show no cloth.
- A person's page. A board exists, with three of their objects wrapped in a band; it can come back later.

## Anti-goals

- Cloth that looks dirty, or a shape with no reason to be there.
- A ring that looks like a vinyl record: no coloured disc, no hard rim, no even furrows all the way round.
- Someone else's drawing altered, stretched or joined to anything.
- An app that comments on someone writing less than before.

## What exists today

- **Cover** (`MonthCover.swift`, `Garland.swift`): flat seals on a dotted ring, up to eight soul glyphs inside, then the summary, "the persons, in order of appearance" and the colophon. The Home card and the deck's end card reuse the garland.
- **Ranking**: `path_month_wrap` ranks `persons` by presence, but sends them only from three pebbles. `cover.souls_in_order` is by first appearance and always there.
- **Where the cover shows**: as the first card of the deck (`MonthDeckCard.swift`), with a ruled margin on its left that holds the month and the stepper, clipped to the card. With Reduce Motion, VoiceOver or accessibility text sizes, `MonthPage` is a plain vertical page instead and the cover lies on it with no card. The boards show a card without the margin.
- **Opened pebble** (`HeldCardPage.swift`): top bar, object, then the note, the sharing row, the voice, the collections and the pebble block.
- **Profile** (`YouHeader.swift`): the glyph in a flat pentagon, the name, "Member since", the Ripples line. Settings sits in the navigation bar.
- **Link between a person and a connection**: `souls.connection_id`, written by `link_soul`. The web can set it. **iOS cannot yet: it is the last part of #1914**, and #1915 on Android.
- **What a connection sees**: `get_connections` returns a name and a glyph, nothing else.
- **Ripples**: `v_ripple` gives a level from 0 to 6, from the pebbles created in the last 28 days. A public profile already shows it.
- **Drawing**: `@pbbls/stones` describes the stones once and writes the Metal and GLSL code. It already turns any user drawing into distances, which is what thread needs.

## Approaches for the drawing

- **A. A shared engine, drawn on the GPU off screen, pictures kept.** The way the stones work. One description for iOS and Android, every user's drawing handled alike, nothing to download. Cost: a shader to port first. **Picked.**
- **B. A Swift version on the CPU.** Simpler to start, but slow at three pixels a point, and to be written again for Android.
- **C. Pictures made by the server.** Light on the phone, but nothing offline, a new service to run, and users' drawings sent through it for no gain.
- **D. Ready-made cloth images with flat strokes on top.** Cheapest, but the thread looks printed. The boards showed that the relief is what makes it work.

## Design

Items marked *(proposed)* are this document's calls. The others apply the decisions above.

### C1. One engine for cloth

- A new package, `packages/cloth` (`@pbbls/cloth`), describes the sand, the cotton, the thread, the letters and the patch. It generates the code each app keeps, as `@pbbls/stones` does, and CI fails when a copy is stale.
- It uses `@pbbls/stones`' reading of a drawing (at most 700 segments, dots kept). The stones do not change; their package gains one field, so kept stones are drawn again once, identical.
- Colours live in the package, so feature code carries no colour literal and `ThemeLiteralsTests` stays green.
- The approved drawing code is in `assets/2026-12-29-cloth/`: `sand.ts` (branch `"seul"`), `cloth.ts` (`draw` with kind `"coton"`, `lettering`, `ribbon`, `patch`) and `cloth-data.mjs`. It is reference material: it imports files that are not in the repository and does not run there.

### C2. Drawing cost

- Pictures are drawn off the main thread and kept on disk, named by the engine's version and their inputs. The cache has a size limit.
- Limits to check on the iPhone 15 before any screen is built, all *(proposed)*:

| | Limit |
|---|---|
| One band, one patch or one sand, first time | 100 ms |
| The same, from the cache | 10 ms |
| Memory while drawing | 40 MB above rest |
| Added to the app's download | 1 MB |

- If a limit is missed, stop and show the maintainer the figures before going on.
- While a picture is not ready, or if the GPU is unavailable, the app draws flat cloth in the right shape, the glyph as plain strokes in the thread's colour, and the name as text. Never an empty space.

### C3. The cover

**The ring**
- Day 1 is at the foot, then clockwise, 32 places. Stones are about 19, 28 and 40 points wide by intensity, shrunk together when the month is full, and kept 5 points apart. These are the sizes of the approved picture: `ring(m, 131, 90, 168, 1.35, 0.87)` in `sand.ts`, whose 0.87 applies to the 22, 32 and 46 of the code.
- Stones come from the existing stone engine and its cache.
- Empty days leave the sand undisturbed: no socket, no dotted line, no leaf, no day numbers *(proposed; the approved board has none)*.
- In the middle: the month's place in the year, its name, the year. No glyphs.

**The sand** (points, in a 361 square, ring radius 131)
- Furrows are 4.8 apart. A stone has two, three or four around it, by intensity.
- At each point there is one furrow and one strength, never a sum. Where the ring meets a stone, both are at their lowest.
- Strength is `0.17 + 1.03 · exp(−(d / 15)^1.25)`, `d` being the distance to the nearest stone. The ring's half width is `25 + 16 · exp(−d / 26)`.
- The centre stays smooth behind the words. Light comes from the top left, on the card's own paper.
- **That paper is white**, the month card's `stock`: `255 255 255` by day, `27 27 30` by night. The maintainer chose it on 2026-12-30, after trying four papers with the real sand. The sand above was made for the app's cream `surface` (`254 249 239`, night `19 19 21`), so its light and shade were tuned and approved again that day, on an iPhone 15: by day the shade is half as deep again and carries the relief alone, since nothing is lighter than white; by night the light is unchanged. The grain stops with the sand. The furrows did not change.

**Under the ring: the band, and nothing else.** It wraps the whole card, 112 high, 3 points wider than the card on each side, whatever the card's width, its ends folding out of sight. Three people at most, glyphs 52 wide, names under them.

- "And three others" goes with the other lines *(proposed)*: the persons card gives everyone.
- VoiceOver still says the month, the number of pebbles and the number of people. The words leave the picture, not the page's description.
- The month's emotions and domains stay on their own cards.

**Cases**
- One or two people: centred. Nobody: no band, and the ring is centred on the card.
- **In the deck**, the cover card drops the left margin, its month and its stepper, and uses its full width. The band has to wrap the whole card, so it is drawn outside the card's clip. The other cards keep their margin.
- **On the plain page**, the cover gets its own card paper, so the band still has something to wrap *(proposed)*.
- **Height**: ring and band need about 500 points. A taller card shares the room left above and between them. On a shorter one the band keeps its size, since names must stay readable, and the ring shrinks as a whole, stones, furrows and distances together. Today's scaling shrinks a card's content but not its paper, so it cannot be used here: the band would no longer reach the card's edges.
- The plain page scrolls, so there the cover is always complete.
- **Intro**: the stones land in day order as today, and the sand appears under them over the same time. The band then arrives on the names' beat, whole. The summary's and the colophon's beats go. Reduce Motion shows the settled cover.
- The deck's end card shows the same ring, without a band. The Home card keeps today's small garland: at 116 points the sand cannot be read *(proposed)*.

**Server**: `cover` gains `souls_by_presence`, soul ids by number of pebbles, then first appearance, then id. It goes into `path_month_wrap` and `path_month_cover` together, since `verify-home.ts` holds them equal. `souls_in_order` stays for installed builds.

### C4. The band on an opened pebble

> The sizes, the thread and the names of C4 and C5 changed on 2026-12-31: see `docs/superpowers/plans/2026-12-31-three-stitches.md`. That plan wins.

- It sits under the object and above the note, edge to edge, 146 high. Its first 34 points pass behind the foot of the object, whatever the object.
- Glyphs are 54 wide, centred 76 from the top, with the name's baseline at 126.
- Each person takes the wider of their name and 68 points, with 26 between two people and 26 at each end.
- If everyone fits, they are centred and the band does not scroll. Otherwise it starts at the first person and scrolls sideways; when the screen's edge would fall exactly between two people, the gaps widen so that someone is visibly cut. However hard it is scrolled, no end of the cloth ever comes inside the screen, and it comes to rest with a person whole at the start of the screen, or on one of its ends (maintainer, 2026-12-30).
- Order: the one the object already uses.
- It fades with the page's chrome, like the blocks below. It never flies with the object.
- A moment without people has no band.
- **Part 3 covers moments that have a pebble.** A moment without one also has people in the database, but iOS does not read them yet: `path_moments` sends people inside the pebble only, and "Who was there" is the first part of #1914. Its band comes with that part.
- The band draws from the opening's first frame with the people already known, and is completed when the moment has loaded.
- The object's printed names stay.
- Tapping a person does nothing in this version *(proposed)*.

### C5. Glyphs and names in thread

- The drawing keeps its proportions and fits the room given. A tiny drawing is not blown up: below 90 of its 200 units it stays small.
- Thread width follows the size, between 1.05 and 2.5 points on a band.
- Names: Ysabeau 600, 16 points, letter spacing −0.15.
- A name wider than 120 points is shortened with an ellipsis *(proposed)*. VoiceOver reads it in full.
- A person who still has the default glyph gets that glyph, embroidered.
- **Large text**: names grow with the text size up to 24 points and the band grows with them. At the accessibility sizes the names leave the cloth and are set as ordinary text below it, wrapping freely *(proposed)*.
- **VoiceOver**: the cloth is decorative. The band is one element: "With Mara, Alexandre and Grand-Maman".
- Contrast between thread and cloth is measured on the finished picture: 4.5 to 1 for names, day and night.

### C6. The patch

**Its drawing**
- Shapes: round, pebble, pentagon, hexagon, shield. All free *(proposed; selling shapes is an idea in the logbook, not a decision)*. The pentagon is the profile's shape today.
- Colours: nine sets of three threads (cloth, border, drawing), listed in the appendix.
- **Before any choice**: everyone has a patch. Its shape and colours are decided with the maintainer at part 4. The thing to avoid is a band full of identical patches.
- The ground's pattern fades out around the drawing.
- The glyph is the profile's, the one connections already see.

**Its stitching**

| Ripples level | Pebbles in 28 days | The patch shows |
|---|---|---|
| 0 | 0 | the cut piece, held by a plain stitch |
| 1–2 | 1–8 | + the thick border |
| 3–4 | 9–16 | + the inner line |
| 5–6 | 17 or more | + the embroidered ground |

- When the level goes down, the patch is simply drawn with less. No message, no badge, no animation *(proposed)*.
- The chosen ground is kept while it is not visible, and the editor says from which level it shows.
- **Everyone sees the same patch**, stitching included: its owner, their connections, and anyone if the profile is public. A public profile already shows the Ripples level; connections of a private profile will now be able to guess it.
- The scallop is drawn by the engine from the start, but nothing can grant it until donations exist, so the app does not show it.

**The editor**
- It opens from the patch on the profile. It offers shape, colours, ground and tongue, with a live preview at today's stitching.
- Until the Karma review gives prices, only the free colours are offered. After that, a colour not owned shows its price in Karma and can be tried in the preview. Buying asks for confirmation.
- The glyph still changes in Settings, as today.
- **This screen has no board yet. It is drawn and approved before it is coded.**

### C7. The tongue

| | Round | Split |
|---|---|---|
| Width | 172 | 164 |
| Height from the top of the screen | 250 | 282 |
| Cut | none | 36 deep |
| Patch radius | 60 | 60 |
| Patch centre from the top | 162 | 158 |
| Name starts at | 268 | 296 |

- These figures are for a screen with a 59-point top inset. Elsewhere the tongue is moved by the difference, so the patch always clears the camera and the clock.
- The tongue belongs to the page and scrolls with it. The cloth continues above the screen, so pulling the page down never shows its upper end.
- It passes under the status bar and the navigation bar. Settings stays where it is, and the bar has no ground of its own while the tongue is under it.
- Below it, nothing changes: name, "Member since", Ripples, counters, sections.
- Round is the default, and both are free and can be changed at any time *(proposed)*.
- Someone with no glyph gets the patch with the placeholder drawing used today.

### C8. A patch on a band

- It appears when the user has linked the person to a connection, and only then.
- It takes the glyph's place, at a radius of 31 on the cover and 30 on a pebble. The name under it is the one the user gave that person, not the connection's.
- If the connection ends, the link is cleared by the database and the person goes back to being embroidered. Nothing is announced.
- If the patch cannot be loaded, or the connection has no glyph on their profile, the person stays embroidered with the glyph the user gave them.
- The other person never learns that they are on someone's band.

### C9. Data

| Table | Holds | Access |
|---|---|---|
| `patches` | one row per user: shape, thread, ground, tongue | the owner reads; written by RPC only |
| `patch_threads` | the nine sets: slug, price, order, active, free or not | signed-in users read |
| `patch_thread_unlocks` | which user owns which set, the Karma event, the price paid | the owner reads; written by RPC only |

- `get_my_patch()` returns the choices, the stitching to draw (1 to 4), the sets with their prices and the ones owned. With no row it returns the starting patch. The mapping from Ripples lives here, not in the apps.
- `save_patch(payload)` refuses a set that is not owned and any unknown value.
- `buy_patch_thread(p_thread_id)` waits for the Karma review. It goes through `spend_karma` in one transaction. Buying twice changes nothing and costs nothing.
- `get_connections()` adds `peer.patch`: shape, thread, ground and stitching, the starting patch when they never chose. Never the Ripples level, never what the person owns, never their tongue.
- `get_public_profile()` adds the same `patch`. It already returns nothing for a private, hidden or blocked profile, and the patch follows.
- Slugs an app does not know fall back to pentagon, `garance` and soft rays, so a later shape does not break an installed build.
- `purge_account` clears `patches` and `patch_thread_unlocks`, with their seed and zero-row check in `verify-account-purge.ts`. The access rules join `rls-expectations.json`.
- **Data safety**: no new kind of data is expected. Connections will see a level drawn from how often someone writes, so check what the privacy policy says they see before part 4 ships.

## Parts

One part, one pull request, checked on the maintainer's iPhone before the next. Nothing in cloth is shown to users before the part that owns it.

1. **The cloth engine.** The package, its iOS side, a test page in the developer lab, and the figures of C2.
2. **The cover.** `souls_by_presence`, the ring, the sand, the band without patches, the lines removed, the intro.
3. **The band on a pebble.**
4. **The patch's data.** Tables, RPCs, `peer.patch`, checks.
5. **The profile.** The tongue, the patch, the editor. The editor's board comes first.
6. **Patches on the bands.** It works for links made on the web. Making a link on iOS comes from its own session.
7. **The public profile on the web.** The patch in place of the glyph, drawn by the same engine.
8. **Buying colours**, once the Karma review is done.

Part 3 needs only part 1; part 2 adds one small migration of its own; part 4 needs nothing. Android gets its own plan after part 3.

## Proof

- The engine is compared with the approved pictures on the same inputs, by eye at three pixels a point: the band with six people, both tongues, the light, typical and full months, day and night.
- Nine difficult drawings from the boards: a line, a dot, a scribble, a word, a tiny corner, a spiral, a long wave, dots, a dense thick one.
- The cover with 0, 1, 2, 3 and 9 people, 1 pebble and 60 pebbles, on the smallest supported phone and the largest.
- The band with 1, 2, 3, 4 and 12 people, on every object.
- The database harnesses for the ranking, the refusals of `save_patch` and `buy_patch_thread`, a removed connection, a blocked person and a purge.
- On the real phone: the faint ring outdoors, the tongue around the camera, pulling the profile down, scrolling the band inside the page.

## Left for later, on purpose

- The starting patch: with the maintainer, at part 4.
- The editor's board: before part 5.
- Prices, and which colours are free: the Karma review.

## Appendix: figures from the boards

**Cloth and thread (RGB)**

| | Cloth, dark to light | Thread | Hem stitches |
|---|---|---|---|
| Day | 233 223 203 → 248 241 227 | 44 60 98 | 206 190 160 |
| Night | 44 43 46 → 68 67 71 | 240 231 212 | 128 125 124 |

The hem is folded about 7 points in and held by stitches 5 points from the edge, one every 4.2.

**The nine sets (cloth, border, drawing)**

| Slug | Cloth | Border | Drawing |
|---|---|---|---|
| `garance` | 152 54 46 | 238 224 198 | 247 240 224 |
| `sapin` | 44 76 64 | 216 172 88 | 245 238 219 |
| `nuit` | 40 53 86 | 218 150 96 | 245 238 219 |
| `ocre` | 210 156 70 | 70 48 38 | 60 42 36 |
| `prune` | 98 58 86 | 228 172 152 | 246 230 214 |
| `ecru` | 241 232 211 | 40 53 86 | 152 54 46 |
| `ciel` | 134 166 182 | 246 239 222 | 36 50 76 |
| `rose` | 230 180 172 | 122 50 62 | 122 50 62 |
| `encre` | 44 42 46 | 198 96 68 | 234 204 156 |

**The patch, as shares of its radius R**: border 0.115 (cut piece 0.05), inner line 0.05 wide starting 0.17 from the edge, thread 0.05 with a floor of 1.15 points, sixteen rays.

**Inputs** in `assets/2026-12-29-cloth/inputs.json`: the people's drawings, the nine difficult ones, the three months. **Pictures** beside it, with more sands in `sand/` and the patches in `patch/`: `seul-type` (sand), `b-r-couv` (the cover's band), `b-r-six-droit` and `-nuit` (six people), `b-r-langue-rond`, `b-r-langue-fendu-nuit` (tongues).
