# @pbbls/cloth

The engine of the raked sand, the cotton with its thread and names, the tongue and the patch, and the only place where they are described. Never tune cloth in an app: change it here. Design: `docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md`; its approved pictures and the code that drew them are in `docs/superpowers/specs/assets/2026-12-29-cloth/`.

- `src/types.ts` is what can be asked for: a `Piece`. Lengths are points, never pixels.
- `src/plan.ts` works out everything before any pixel: sizes, columns, and what the shaders receive. `src/glsl/` holds the shaders; `src/renderer.ts` only runs a plan through WebGL2.
- `src/ring.ts` places a month's stones, `src/row.ts` a band's people, `src/outline.ts` a patch's edge, `src/tongue.ts` the two tongues. `src/thread.ts` turns a drawing into thread with the stones' own reading of it (`@pbbls/stones/sign`), so a change there moves cloth too.
- `src/colours.ts` holds every colour, `src/limits.ts` the sizes that shaders and plan share.
- `scripts/ios/uniform-table.ts` is the only list of uniforms, and its order is a memory layout.
- `src/version.ts` is generated: a digest of everything that changes a drawing. Run `generate` after any change in `src/`.
- `golden/ring.json` comes from the approved picture's own code, never from `ringOf`.

What a renderer must respect:

- Cloth is drawn in columns at twice the density, then each pixel is the mean of four. A pixel's place comes from its number in the whole cloth (`uOrigin`), or a line shows where columns meet.
- The app writes the names, since only it has the font: once a column, in the slice `Column.letters` gives, never in one mask for the whole band, which a phone's textures cannot hold. In a browser, write them in black: white text comes out with another weight.
- The picture is premultiplied, and larger than its cloth by `Plan.pad` on each side. A patch is a picture of its own, laid over the band.
- Nothing runs at rest. Importing the package from server code is safe.

| Command | Does |
|---|---|
| `npm run build` / `npm run test` | typecheck / Vitest |
| `npm run generate --workspace=@pbbls/cloth` | writes the generated files |
| `npm run check --workspace=@pbbls/cloth` | fails when one is stale (CI) |
| `CHROME=<path> npm run pictures --workspace=@pbbls/cloth -- build/pictures` | a page that sets each approved picture beside the engine's, with the contrast of the names, the joins and the times |

After a change to a shader, a colour or a layout, run `pictures` and look at every pair. A difference the page does not explain is a fault of the engine: fix the engine, never the approved values. Its pictures are never committed.
