# The new stones in the apps — delivery plan

Spec: `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md` (N1–N12). Stack 1 is detailed here. Stacks 2 to 5 get their task lists when Stack 1 has landed, because its results decide theirs.

| Stack | Holds | Size | Needs |
|---|---|---|---|
| 1 · Foundation | database, package, shaders, signs | L | – |
| 2 · Web | drawing queue, Path, opened pebble | L | 1 |
| 3 · iOS | Metal, pictures, screens | L | 1 |
| 4 · Android | OpenGL, layout port, pictures, screens | XL | 1 |
| 5 · Ceremonies | web #1693, Android #1692, iOS; detailed in `2026-12-29-stone-ceremonies.md` | L | 2, 3, 4 |

Stacks 3 and 4 can run side by side once 2 has proved the queue. Issues to create: one back-end, one package, one per client; milestone to confirm with the maintainer.

## Stack 1 · Foundation

**Part 1 — `feat(db): a pebble can hold a second emotion`** (N7)
- [ ] Migration: column, foreign key, `check (secondary_emotion_id <> emotion_id)`.
- [ ] `complete_pebble`: re-emit from the **latest** body on `main` (`20261228090000_moment_souls.sql` or later), diff to prove only the emotion lines moved. Errors: `too_many_emotions`, `duplicate_emotion`.
- [ ] Re-emit `v_moments_full` and `path_moments`, each from its latest body. Another session is changing `v_moments_full` and `complete_pebble`: re-check before pushing.
- [ ] Harness `verify-moments.ts`: create with one and two; replace; old build edits the main and the second survives; main set to the second clears it; three refused; equal refused; a shared moment returns no emotion.
- [ ] `db:types`, all harnesses, purge harness. Push to the shared project only on the maintainer's word.

**Part 2 — `chore(core): move the stone engine to its own package`** (N1)
- [ ] Move only. The blog imports `@pbbls/stones`; its pictures come out byte-identical.
- [ ] Move the shared outline fields too. Tests move with the code; CI job on the pattern of `icons.yml`.

**Part 3 — `feat(core): the approved grain, and shaders phones can run`** (N6)
- [ ] Integer hash from the atelier's `grain/hash.mjs`, in GLSL and in the opal's script; looped probes; opal storage fix.
- [ ] Compare the twelve board stones with `grain/out/after`: at most 0.1 level of mean difference.
- [x] Slim the hot crack's bake and the night opal's light (2026-12-26: 109 to 57.5 MB, pictures identical). Measure on the Pixel 8 with the bench. **Target: under 60 MB for all nine, with no visible change.** If missed, test the short-lived process, then report before going on.
- [ ] Redraw the blog's pictures. Open the blog on the Pixel 8 in Chrome.

**Part 4 — `feat(core): a stone from a real pebble`** (N3, N4, N5)
- [ ] `stoneFor({ positiveness, intensity, families, strokes, pebbleId, displayed })`. Tests for each rule of N3; palettes equal `reference/emotion-categories.json`.
- [ ] Signs by strokes: flattening, simplification to 700, dots, size floor. Fixtures: the 18 defaults, a dot, a dash, a 788-segment drawing, a dense scribble.
- [ ] Three detail classes; boundaries tested at 60 and 140.
- [ ] Precomputed fields, no half-second at start.
- [ ] Golden set: 60 stones covering nine materials, three classes, one and two emotions: inputs, layout numbers, pictures.
- [ ] One contact sheet of the 18 signs on nine materials, for the maintainer.

**Part 5 — `feat(db): new default signs for eleven domains`** (appendix)
- [ ] Migration replacing the strokes of each domain's glyph in place, by domain slug, as `admin_set_domain_glyph` does. Sources: the atelier's `domain-glyphs/defaults-2026-12-25/candidates.json`. Stroke width 6 in the 200 box.
- [ ] Test: each stored sign flattens to the same segments as its source. The blog showcase takes the live identity and weather signs.
- [ ] Check in today's apps too: the old stones wear these signs until the new ones ship.
- [ ] Push only on the maintainer's word.

Parts 1 and 5 touch nothing the others need. Parts 2 → 3 → 4 go in a row.

## Stack 2 · Web, in outline
1. Kept pictures and the drawing queue (N9), behind no screen. Riskiest part: do it first, try it on the iPhone, the Pixel and Firefox.
   - Built 2026-12-26 (#1887): `apps/web/lib/stones/pictures/` and `components/stones/StonePicture.tsx`. A worker draws; the page itself does where workers have no WebGL.
   - Measured on the Mac in Chromium: a first screen of 56 px stones in about 1 s, 0.03 s once kept, 800 stones scrolled without a missed frame, 6 to 21 KB a picture. On the Pixel 8 (Chrome) and the iPhone 15 (Safari) the page stays fluid while stones are drawn, and a kept screen shows in about 0.1 s. Firefox is not measured.
   - The first stone of each matter costs its shaders' build, once: 1 to 4 s on the Pixel, 1 to 2 s on the iPhone. All nine at once, never seen before, take 23 s and 14 s; the phones then remember them, at least in part. Building them side by side was tried and dropped: 12 s instead of 14 on the iPhone, and a page frozen for 5 s on the Pixel. Lighter shaders are the way, if it matters: the geometry program holds the whole bake.
   - The Pixel's jolt of about 0.3 s while scrolling, found and fixed: the pictures were not all kept. A few stones were still to draw, and Chrome on Android builds shaders on the thread that shows the page, even when a worker asks. No stone is started now until the page has rested for 0.2 s. Left: a scroll begun while a material is already being built can still stop for up to 0.5 s, once per material. Only lighter shaders would shorten that.
   - Lighter preparation, 2026-12-26: a first stone on the Pixel now takes 0.7 to 1.5 s instead of 1.4 to 4.1 s, matter by matter, with every cache defeated. Three changes: the geometry pass is one small program for all matters (the matter's own program is drawn four more times for the heights, instead of being built twice); loops start from a uniform that is always 0, so the phone's compiler builds them once instead of copying them out; the malachite's colours are a table. The 66 golden stones, the arrivals and the close views differ by 0.003 level in 255 on average. A further stone costs 0.05 to 0.1 s instead of 0.03 to 0.06 s. The ports should take the same shaders.
   - The final build on the Pixel: 0.7 to 1.4 s for a first stone. A full screen of nine matters never drawn before takes 13 s instead of 23 s; the same screen kept, 0.14 s.
   - On the iPhone 15 the gain is smaller: a first stone takes 0.9 to 1.4 s instead of 1.1 to 2.0 s, the nine-matter screen 12.6 s instead of 15.0 s (no cache could answer, either way). Each further stone costs more: about 0.09 s instead of 0.05 s. Scrolling never stops, even during a preparation: longest frame 32 ms.
   - Open, seen on the iPhone: at one address, the one used for days of tests, reads from the kept pictures stopped answering, in every new tab. The page still draws its stones after its 4 s of patience, on every visit, and reads nothing back. Six fresh addresses never did it, including one left in the middle of drawing. Closing every test tab in Safari cured it at once: three visits in a row read in under 0.05 s. So another tab of the same site was holding the database; which one, and what it was doing, is not known. Left to decide: after one silence, stop waiting for the storage, so that new stones do not each wait 4 s.
   - Seen by the maintainer on the phones, and fixed: at 56 points the dark stones wore a pale rim and the starry opal's gold looked raised. The night glow of the labradorite and the mended basalt was a wide band all round, it is a hairline on the lamp side; the night opal's crust was lightened and smoothed when small, it keeps the large one's; the small gold was wide, flat and ringed with a soft shadow, it has its dark wall back.
   - Then the root of it: up to 60 points the engine used the simple drawing meant for 34. The board was approved at 74 points and more, always with the full one. The limit is now 40, so a list shows what was approved. On the Mac a stone costs 0 to 20 % more to prepare. On the Pixel 8 the difference is lost in the noise: first screen 6.5 s against 6.3 and 6.5 s once the matters are built, 101 ms a stone against 96 and 99, no slow frame while scrolling, 14 KB a picture against 13. The very first visit still takes 13 s, as before. Not measured on the iPhone.
   - And an old bug of the night opal, there since the atelier: the reflection along the rim of its polish leaked over the whole face as grey smears. It stays on the rim now. Five pictures of the blog and its cover were drawn again.
   - Lesson: judge every matter at the size of a list, on the dark theme, beside its larger self. The golden sheet shows each only once.
   - Tried and dropped: one loop for the paired calls `vec2(noise(a),noise(b))`. About 4 % less, not worth the extra code.
   - Still true: a scroll begun while a matter is being built can pause. Swiping on purpose during the preparation, the longest page frame was 0.17 and 0.22 s with the lighter matters and 0.12 s twice with the former ones, so no gain is shown there. It depends on where the swipe falls.
   - Lesson: count what a phone's compiler builds, not what the shader draws. Replacing a function by almost nothing, one at a time, shows in a minute which one costs.
   - Lesson: a worker keeps the page's script free, not its display. Measure while scrolling and drawing at once, not only at rest, and check that a "kept" run draws nothing.
   - Lesson: a Turbopack worker gets its settings after the `#` of its address, and loses them when a service worker answers for its file. Try the production build with the service worker on: the development server shows nothing of it.
2. Path, lists and cards.
   - Built 2026-12-26 (#1887): `MomentStone` draws a moment's stone in lists and cards, `SpineStone` on the Path, with its rings, its dip and its glint kept. The second emotion is read. A list shows its stones at 56 px instead of 40, where the engine gives the full drawing. A moment with no pebble is the grey outline on the Path too.
   - One silence of the storage is enough: the stones waiting are drawn, the next ones do not wait, and a late answer is still taken.
   - Lesson: a page in a hidden browser pane paints nothing, so nothing comes near the screen and no stone is asked for. Look at `performance.getEntriesByType("paint")` before suspecting the queue.
3. The opened pebble with its light (N10), edit preview, success step.
   - Built 2026-12-27 (#1887): `OpenedStone` on the read page and the success step, `MomentStone` for the edit preview. `lib/stones/light/` leans the light: the kept picture shows first, and a worker of its own draws the same stone once the pointer moves. A mouse leads it from anywhere on the page, a finger only from the stone, so scrolling never builds a matter. The phone's own tilt is left to the native apps: a web page would have to ask for it.
   - Nothing runs at rest: no worker before the first lean, no image once the light has settled, the worker closed after 20 s of stillness or as soon as the page is hidden. Reduced motion keeps the picture. A web page cannot read the low-power mode.
   - Where workers have no WebGL there is no light, only the picture: building a matter on the page freezes it.
   - The edit preview keeps the second emotion, as `complete_pebble` does, unless it becomes the main one.
4. Remove the old stones.
   - Built 2026-12-27 (#1887): `LitStone`, `PebbleVisual` and its frame, the client render engine, the carvings with their generator, and the nine `public/pebbles` files are gone. `lib/engine/seed.ts` stays, for the achievements.
   - Kept on purpose (N11): the engraved seals (`StoneSeal`), the Path's rings, dip and glint, the grey outline, the valence figures. `StoneSprite` holds only what these draw from.
   - The glyph safety gate (#829) moved to `lib/stones/glyph-xss.test.ts`. It now covers the two places that still write a glyph's strokes into the page: the seals, and the silhouette of a stone that cannot be drawn.

**Shipped 2026-12-27 (#1890, #1892, #1894), then checked in production on sandbox data, service worker on:**

| Browser | An opened pebble's stone | Its light | Scrolling |
|---|---|---|---|
| Chrome, Pixel 8 | 0.9 s | works, 0.8 s after the touch | 660 frames, no jolt |
| Safari, iPhone 15 | 0.65 s | works | 361 frames, none slow |
| Safari 26.5, Mac | 0.4 to 1 s | works | not measured |
| Firefox 162, Mac | 1.6 to 2.2 s, about 7 s on a new profile's first visit | works | not measured |

On the iPhone, lists at 56 points show in about 0.5 s; 16 to 21 new stones take 3.3 to 4.3 s, no frame over 24 ms. Not checked: how the light feels under a real finger, and reduced motion on screen.

Lessons learned at the end of the stack:
- Time the production build only. The development server showed the Path's stones after 15 s, the production build showed seven in 1.3 s.
- A hidden window draws nothing, by design. It looked like a fault twice, in the browser pane and in Safari on the Mac. Check `document.hidden` first, and bring the window to the front before each page.
- When a check fails, suspect the check too. On the last day every alarm came from the scripts: a hidden window, the wrong element scrolled, stones counted as waiting while they were outside the clip of their scrolling table. Count only the stones a person can see.
- Try the light on real phones, with the service worker on, before production. This time it was only done after.
- Remove the old code last, in a PR of its own: about 2,500 lines went with no change on screen.
- Removed code can take a safety test with it. The glyph gate (#829) tested the old components and had to move first. Read the tests a removal deletes, and ask what each one still protects.
- No Git conflict does not mean the whole still works. `main` had moved (#1891) just before the merge: rebase, then run every check again.

The second emotion's question (N8) belongs to Part 6 of the creation flows plan (`2026-12-24-web-moment-to-pebble-flows.md`, Tasks 10 to 12). That part shipped asking for one emotion; the second was added after it.

## Stacks 3 and 4, in outline
Stack 3 (iOS, #1900) is detailed in `2026-12-27-new-stones-ios.md`. Its engine was proved on the iPhone 15 on 2026-12-27: the web's stones within 0.2 levels, a first stone in 0.6 s at most. The figures are in its Task 5.

Built in six parts by 2026-12-29; all on `main` since that day. Lessons:
- Compare memory with a build that lacks the new stones before blaming them. The same walk gave the same figures with and without.
- Preparing a stone costs more than drawing it. Laying out several at once took a list of 26 stones over the nine materials (first look, iPhone 15) from 2.8 s to between 1.8 and 2.4 s.
- A test must not assume an order or a delay. A loaded CI machine found several that this Mac never failed.
- A light that moves can be drawn smaller. At two thirds of the side the white opal and the malachite went from about 33 to 60 images a second; the night opal reaches 35.

Stack 4 is detailed in `2026-12-27-android-new-stones.md` (#1899). Parts 1 to 6 are on the Play internal track since 2026-12-28; the Pixel 8 draws the web's stones within 0.3 levels. Part 7 removes the old ones; the lessons are at its end.

Each: engine and golden set on the real phone → pictures and preparation → screens → light → removal of the old stone. Android starts with the layout port. The bench apps are in the atelier, `phones/`. The pickers of the current apps keep one emotion until the phones get the new creation flow; the second survives an edit (N7).

From the web: start on the real phone, by timing the first stone of each matter, since preparing a matter costs far more than drawing a stone. Always keep a step to fall back on: flat shape, then picture, then light. Judge each matter at the size of a list.

## Checks that close a stack
- Golden numbers and pictures on the platform.
- A signed-in pass: scroll a full year, dark and light, airplane mode, memory after ten minutes.
- The same ten pebbles photographed on the three platforms, side by side.
- Decision log: this supersedes 2026-12-24's "on the blog only" and, for two places, 2026-11-26's "the tilt light goes".
