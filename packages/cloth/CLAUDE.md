# @pbbls/cloth

The engine of the raked sand, the cotton with its thread and names, the tongue and the patch, and the only place where they are described. Never tune cloth in an app: change it here. Design: `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`; its approved pictures and the code that drew them are in `docs/superpowers/specs/assets/2026-12-29-cloth/`.

- `src/types.ts` is what can be asked for: a `Piece`. Lengths are points, never pixels.
- `src/plan.ts` works out everything before any pixel: sizes, columns, and what the shaders receive. `src/glsl/` holds the shaders; `src/renderer.ts` only runs a plan through WebGL2.
- `src/ring.ts` places a month's stones, `src/row.ts` a band's people, `src/outline.ts` a patch's edge, `src/tongue.ts` the two tongues. `src/thread.ts` turns a drawing into thread with the stones' own reading of it (`@pbbls/stones/sign`), so a change there moves cloth too.
- A drawing on cotton is sewn in back, stem or satin stitch (`Mark.stitch`); their lengths and widths are `STITCHES` in `src/limits.ts`, and the shader reads a mark's from `uPens`. A patch keeps its own thread. The look was chosen on `docs/superpowers/specs/assets/2026-12-31-stitches/`, which replaces the approved bands.
- A name is one fine thread along the middle of its letters. `src/data/letters.json` holds those lines, the widths and the kerning, traced from the font by `npm run letters`: never edit it. Put a letter right in `src/data/letters-by-hand.json` (`"x y x y;x y …"` in thousandths of the letter's size, y downwards from the baseline, one point for a knot), which no command writes and which wins, under the letter's accents too.
- A band says its names in `Band.names.texts`. `Plan.unsewn` lists those with a sign the alphabet lacks: the app writes these whole with the font, and only these. A band without `texts` leaves them all to the app.
- `src/colours.ts` holds every colour, `src/limits.ts` the sizes that shaders and plan share, `src/lettering.ts` how the names are written.
- `scripts/ios/uniform-table.ts` is the only list of uniforms, and its order is a memory layout.
- `src/version.ts` is generated: a digest of everything that changes a drawing. Run `generate` after any change in `src/` or `scripts/ios/`. It does not count the hand-written Swift (`ClothLetters`, `ClothPainter`) nor the font.
- `golden/ring.json` comes from the approved picture's own code, never from `ringOf`.

What a renderer must respect:

- Cloth is drawn in columns at twice the density, then each pixel is the mean of four. A pixel's place comes from its number in the whole cloth (`uOrigin`), or a line shows where columns meet.
- The app writes the names, since only it has the font: a mask a column, in the slice `Column.letters` gives. A name may be written once and copied in each slice (iOS): the rule is that no texture holds the whole band, which a phone cannot. In a browser, write them in black: white text comes out with another weight.
- The picture is premultiplied, and larger than its cloth by `Plan.pad` on each side. A patch is a picture of its own, laid over the band.
- Nothing runs at rest. Importing the package from server code is safe.

| Command | Does |
|---|---|
| `npm run build` / `npm run test` | typecheck / Vitest |
| `npm run generate --workspace=@pbbls/cloth` | writes the generated files |
| `CHROME=<path> npm run letters --workspace=@pbbls/cloth` | traces the alphabet again, after a change of font or of `scripts/letters/` (minutes); then look at every letter in `pictures` |
| `npm run check --workspace=@pbbls/cloth` | fails when one is stale (CI) |
| `npm run jsc --workspace=@pbbls/cloth` | runs `cloth.js` in JavaScriptCore, as on iOS: the ring against its golden, and every plan under 40 ms (Mac only, not in CI) |
| `CHROME=<path> npm run pictures --workspace=@pbbls/cloth -- build/pictures` | a page that sets each approved picture beside the engine's, with the contrast of the names, the joins and the times |

After a change to a shader, a colour or a layout, run `pictures` and look at every pair. A difference the page does not explain is a fault of the engine: fix the engine, never the approved values. Its pictures are never committed.

## What iOS gets

The files listed here are generated, under `apps/ios/Pebbles/`, as for the stones (see theirs). The Swift beside them is written by hand.

- The Metal shaders, `Features/Cloth/Engine/Shaders/` (`scripts/ios/metal.ts`, which also holds `cloth_vertex` and `cloth_reduce`). The app has one Metal library and a flat bundle: no name here may be one of the stones'.
- `Resources/Cloth/cloth.js`, run in JavaScriptCore: `scripts/ios/entry.ts`, whose `cloth…` globals are the whole contract with Swift. It must not import `src/glsl/`, so the list of passes is written out there; `entry.test.ts` holds it to the Metal.
- `Features/Cloth/Engine/ClothLettering.swift`: the rules of the names, as constants, since the app measures names before it asks for a plan.
- `Features/Cloth/Engine/ClothAlphabet.swift` (`scripts/ios/alphabet.ts`): the width of a sewn name, without the script; nil when a sign is missing. The app's tests hold it to the script's `clothNameWidth`.
- `Features/Cloth/Engine/ClothFlatRules.swift` (`scripts/ios/flat-swift.ts`): what the app draws flat until a picture is ready, so its first frame needs neither the script nor Metal. Colours by day and night, tongues, pads, a patch's edge, how a drawing is placed. `scripts/ios/flat.ts` asks the engine for each size; only the share of its colours that the light leaves is set there, by eye beside the pictures. `clothFlat` answers with the same rules, and says where each drawing is sewn: the app's tests hold the Swift to it.
- `Resources/Cloth/cloth-version.json`, the engine's version. Of `scripts/`, it counts `ios/metal.ts` and `ios/uniform-table.ts` only; of the stones, `src/sign.ts` and the two tools that write the Metal and pack its uniforms (`translate.ts`, `pack.ts`). A change to `ios/entry.ts` that moves a picture on the phone needs one in `src/` too, or old pictures stay. Nor does it count the hand-written Swift or the font: after a change to `ClothPainter`, `ClothLetters` or the font that moves a picture, raise `ClothPictureKey.revision` (`Features/Cloth/Pictures/ClothPictureStore.swift`), or old pictures stay on phones.

A uniform set in `src/plan.ts` needs only its line in the table; `entry.test.ts` compares the phone's bytes with what the web's renderer sets, without a GPU.

## What Android gets

Generated, as for the stones, under `apps/android/app/src/main/` (`scripts/android/outputs.ts`). The Kotlin beside them is written by hand, the layout included: Android runs no script.

- `assets/cloth/`: the shaders of `src/glsl/` as they are, and `letters.json`, the signs with the hand's lines already in place.
- `core/common/cloth/ClothData.kt` (the engine's version, colours, limits, stitches, lettering, tongues) and `ClothAlphabetData.kt` (the widths and kerning). The enums they use are written by hand in `ClothTypes.kt`: a new set, shape or stitch needs its entry there.
- `golden/plans.json` (`scripts/android/plans-golden.ts`, which says how to read it): what `planOf` answers, for the Kotlin layout to be held to. Never edit a number to make a test pass.
- `plan.ts`, `thread.ts`, `letters.ts`, `ring.ts`, `outline.ts` and `row.ts` have no generated copy: a change in one is ported by hand, and the golden files say where.
- After a change to the hand-written Kotlin drawing or to the font that moves a picture, raise the number in `CLOTH_PICTURE_VERSION` (`core/data/cloth/ClothJob.kt`), or old pictures stay on phones.
