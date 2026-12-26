# The new stones in the apps — design

**Status:** approved 2026-12-25. Foundation under way: #1876, #1877, #1878.
**Goal:** a pebble is drawn as its new stone on web, iOS and Android, and it is the same stone on all three.
**Look:** approved 2026-12-24, live on the blog (`apps/web/lib/lit-stones`). The new grain was approved the same day for all nine materials. This document changes no look.

## What was measured

| | Web (Mac) | iPhone 15 | Pixel 8 |
|---|---|---|---|
| Same picture as the web | reference | yes | yes |
| One stone in a list | 2–15 ms | 4–23 ms | 20–71 ms |
| Preparing the nine materials, first time | 0.3 s | 12.7 s | 18.3 s |
| Preparing them again | – | not measured | 4–13 ms each, from saved programs |
| Memory | 0.5–11 MB per stone while drawing | 89 MB peak | +109 MB, kept until the app closes |

So: draw a stone once, keep the picture, never draw in a scroll. Android's memory is the one figure that is not acceptable as it stands.

Not measured: Firefox, Android phones without a Mali chip, any low-end phone, battery over a day.

## Decisions already taken by the maintainer

- **Two emotions** per pebble, a main one and an optional second.
- **A moment with no pebble** keeps a neutral grey outline.
- **The sign is live**: changing a domain's sign, or adding the pebble to a collection that has one, redraws the stone. Nothing is frozen.
- **The light moves only where one stone is shown alone**, never in a list.
- **Continuity, not perfection**: a difference no user could see is not a bug.
- **Signs**: one default per domain, listed in the appendix. Reserves come later, with the choice of a sign per domain.

## Design

**N1. One engine, one package.** `apps/web/lib/lit-stones` moves to `packages/stones` (`@pbbls/stones`). It is the only place where a stone is described. Its generator writes what each phone needs and the result is committed, as `@pbbls/icons` does: Metal shaders and the layout script for iOS, GLSL files and data for Android, the outline fields for all. CI fails when an output is stale.

**N2. The layout.** Before drawing, some code places the sign, the vein, the rings. iOS runs the same script as the web in JavaScriptCore, which ships with the system. Android has no such engine, so it gets a Kotlin port, checked number for number against the web's output on a shared set of stones. Set aside: bundling a JavaScript engine in the Android app (weight on every install), and computing the layout on the server (a stone must be drawn offline).

**N3. What a stone depends on.** The same seven inputs everywhere, and nothing else:

| Input | From |
|---|---|
| shape | `positiveness` |
| size and relief | `intensity` |
| material and colours | the families of the one or two emotions |
| sign | the strokes the server resolves today |
| draw of the grain | 1 + FNV-1a (32 bits) of the lowercase pebble id % 99999 |
| detail class | the displayed size, N4 |
| light or dark | the theme |

The draw stops at 99999 because the layouts and the 32-bit floats of the shaders are exact up to there, and each value gives its own grain. Two emotions of one family count as one. The engine's palettes equal the database's today; a test keeps it so.

**N4. Three detail classes.** The layout changes with the displayed size, so the platforms must agree on it. A stone is laid out at 44 (shown up to 40 points), 96 (up to 140) or 240, then scaled. The first limit was 60: a list at 56 points got the simple drawing meant for 34, and lost the carving, the grain and the polish the board was approved with. The choice is in the package.

**N5. Any sign.** Today the engine knows nine drawings by name. It must take strokes, including a person's own glyph: same flattening everywhere, 700 segments at most with simplification instead of a silent cut, dots kept visible, and a floor on size. The floor also fixes the hot crack, which shrinks some signs too far.

**N6. Grain and shader fixes, before any port.** The approved integer hash; the hot crack's probes in a loop (its shader does not link on the Pixel 8, so the blog's stone may be missing there); the opal's one-line storage fix. Then Android's memory: slim the hot crack's bake and the night opal's light, which cause 78 of the 109 MB. This comes first because it edits the shared shaders.

**N7. The second emotion in the database.** `pebbles.secondary_emotion_id`, nullable, different from `emotion_id`.
- `complete_pebble` takes `emotion_ids`, one or two, main first; when present it replaces both. `emotion_id` alone still works for installed builds: it sets the main one and keeps the second, unless they are now equal.
- The two readers that feed a full stone return the second beside the first: `v_moments_full` and `path_moments`. The others feed flat figures, which show the main emotion.
- Statistics, achievements and the month's gem keep counting the main emotion only.
- Nothing about emotions is added to what other people can read.

**N8. Asking for the second emotion.** This amends F17 and F18 of the creation flows spec: question 3, "J'ai ressenti…", accepts one or two. The first one tapped is the main one. The hint says the second is optional. At two, the other cells fade. Untapping the main one promotes the second.

**N9. Drawing and keeping.** One stone is drawn at a time, off the main thread, nearest the screen first, and its picture is kept on the device. The key is every input of N3 plus the engine version and pixel density. While a stone waits, its flat silhouette stands in, in its family colour. If drawing fails for good, the silhouette and its sign stay. Pictures are erased at sign-out.
- **Web:** WebGL2, IndexedDB. Fields are precomputed (they cost half a second of script today). If the browser adds noise to canvas pixels, the canvas is kept instead of a file.
- **iOS:** Metal, 32-bit floats.
- **Android:** OpenGL ES 3 off screen, 32-bit floats, compiled programs saved to disk.
- **Phones prepare** the materials the person's own pebbles use, in the background, at first launch and after an update; the rest on demand.

**N10. Light.** The opened pebble and the end of the ceremony follow the phone's tilt, or the pointer on web. Everywhere else the stone is a picture. Off under reduced motion and low power; stopped when the screen is hidden. This reopens the 2026-11-26 decision (#1690) for these two places only, since all three platforms now draw the same light.

**N11. Where it changes.** Wherever a full stone is drawn today: Path, lists, cards and their objects, the month sheet's milestones, the opened pebble, the edit preview, the success step. Unchanged: the small engraved seals (week contents, wraps, prompts, achievements), the valence figures, and everything other people see.

**N12. Ceremonies last.** The reveals already on the blog follow once the stones are in the apps: iOS adapts its three acts, web (#1693) and Android (#1692) get theirs. Until then each success step shows the finished stone.

## What people will notice

- Every existing pebble changes at once. It has one emotion, so it can only be one of six materials. Onyx, nicolo and mended basalt need two emotions of different kinds.
- Eleven domain signs change, on the old stones as well, as soon as the signs ship.
- Between the web release and the phones', the same pebble looks different on each. Accepted before launch; keep it short.

## Risks

| Risk | Answer |
|---|---|
| Android keeps 100 MB | Settled 2026-12-26: 57.5 MB for all nine. A Mali phone keeps a block per shader size (3, 6.5, 13, 26 or 51 MB, each once), so what only depends on the place is computed before the rest. Measure again when a shader grows |
| First stones of a new install are slow | silhouettes, preparation in the background |
| The Kotlin layout drifts | golden numbers in CI |
| A phone draws the stone wrong | pictures compared on demand on the maintainer's two phones |

**Data safety:** no change. An emotion is already declared, and pictures stay on the device.

## Appendix: default signs

| Domain | Definition | Sign | |
|---|---|---|---|
| Identity | Actualization of Me, myself and I | crowned face | in service |
| Travel | Vacations or adventures across the world | mountain and trees | reworked |
| Health | Health & body | mortar and plants | new |
| Sport | Fitness and physical activities | runner | new |
| Self Care | Taking care of myself | lotus | in service |
| Spirituality | Faith and religion | tree and star | new |
| Work | Recognition & community | axe | in service |
| Finance | Security & comfort | wheat | new |
| Tasks | Things I have to do | pushing a rock uphill | new |
| Education | Learning new things | invented letters | in service |
| Passions | Self-actualization | music notes | in service |
| Events | Things that happen in life | comet | new |
| Weather | Seasons, sun or snow, thunder or rain | sun over clouds | in service |
| Friends | Relationships | two horses | new |
| Family | Those who are part of me by blood or soul | family on a hill | in service |
| Partner | Partner or soulmate | two faces | new |
| Dating | Meeting new people | peacock | new |
| Community | Those who share my culture or values | linked dancers | new |
