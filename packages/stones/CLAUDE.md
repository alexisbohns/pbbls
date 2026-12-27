# @pbbls/stones

The engine of the new stones, and the only place where a stone is described. Design: `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md`.

- `src/rule.ts` says which stone a moment gets. `src/concepts/` holds one file per matter: its shaders (GLSL) and its layout (plain TypeScript). `src/renderer.ts` draws them with WebGL2.
- `src/stone-for.ts` turns a real pebble into its stone: material, seed, size of layout. `src/sign.ts` reads any drawing as a sign. `src/stone-layout.ts` gives the numbers the shaders receive.
- `golden/` holds the reference stones every port must match (`stones.json`), and the drawings they use.
- `fields/` holds the outlines' precomputed fields.
- `src/version.ts` is generated: a digest of everything that changes a drawing. Apps name their kept pictures with it, so run `generate` after any change in `src/`.
- Nothing runs at rest, and importing the package from server code is safe: only the renderer, the field loader and the reveals need a browser.

| Command | Does |
|---|---|
| `npm run build` / `npm run test` | typecheck / Vitest |
| `npm run generate --workspace=@pbbls/stones` | writes the files each app keeps a copy of |
| `npm run golden --workspace=@pbbls/stones` | writes `golden/stones.json` again, only when stones were meant to move |
| `npm run golden:jsc --workspace=@pbbls/stones` | checks it in JavaScriptCore, as on iOS (Mac only) |
| `npm run golden:pictures --workspace=@pbbls/stones -- <folder>` | draws the golden stones; add `signs` for the domains on every matter |
| `npm run compare:pictures --workspace=@pbbls/stones -- <web> <phone>` | holds a port's pictures (Android's stone lab writes them) to the web's |
| `npm run check --workspace=@pbbls/stones` | fails when a copy is stale (CI) |

Never edit a copy in an app by hand: change it here, then `generate`.

A change to a shader, a layout or the rule changes every stone. Draw the blog's pictures again (`apps/web/scripts/render-blog-stills.ts`) and look at them.
