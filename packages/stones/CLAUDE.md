# @pbbls/stones

The engine of the new stones, and the only place where a stone is described. Design: `docs/superpowers/specs/2026-12-25-new-stones-in-the-apps-design.md`.

- `src/rule.ts` says which stone a moment gets. `src/concepts/` holds one file per matter: its shaders (GLSL) and its layout (plain TypeScript). `src/renderer.ts` draws them with WebGL2.
- `src/stone-for.ts` turns a real pebble into its stone: material, seed, size of layout. `src/sign.ts` reads any drawing as a sign. `src/stone-layout.ts` gives the numbers the shaders receive.
- `src/stone-frame.ts` says how many pixels each step takes, for the web's renderer and the phone alike.
- `src/outline.ts` is the phone's flat outline; the web's `silhouette.ts` is held to it by a test there.
- `src/reveals/` holds the births, and `src/reveal-birth.ts` their clock: the tool cuts at one pace whatever the sign, and the film waits for it. They stay out of the version, since no frame of a birth is kept. The first article's births are a frozen copy in `apps/web`.
- `src/reveal-feel.ts` says what the hand feels of a birth: the tool, and the events `src/reveals/felt.ts` lists. What is seen is felt, for every moment, the hard ones too: an event moved or added in a birth's shader is moved or added there.
- `golden/` holds the reference stones and births every port must match (`stones.json`, `births.json`), and the drawings they use.
- `fields/` holds the outlines' precomputed fields.
- `src/version.ts` is generated: a digest of everything that changes a drawing. Apps name their kept pictures with it, so run `generate` after any change in `src/`.
- Nothing runs at rest, and importing the package from server code is safe: only the renderer, the field loader and the reveals need a browser.
- `@pbbls/cloth` depends on `src/sign.ts`, `src/gl.ts` and `scripts/ios/{translate,pack,uniform-table}.ts`: after changing one of them, run cloth's `generate` and tests too.

## What iOS gets

All generated, under `apps/ios/Pebbles/`:

- The Metal shaders (`scripts/ios/metal.ts`).
- `Resources/Stones/layout.js`, run in JavaScriptCore: `scripts/ios/entry.ts`, whose `stones…` globals are the whole contract with Swift. It hands back the finished bytes of every pass's uniforms, so no material, palette or rule is written in Swift. It leaves the concepts' GLSL out: a shader is a constant in capitals ending in one template, or the generator stops.
- `Resources/Stones/fields-v2.bin` (a copy, still gzipped) and `version.json`, the engine's version.

`scripts/ios/uniform-table.ts` is the only list of uniforms: the Metal struct is written from it and `scripts/ios/pack.ts` lays the bytes out from it. A uniform set in `src/uniforms.ts` is set in `entry.ts` too; `entry.test.ts` compares the two on every golden stone, without a GPU. The version does not count `scripts/`: a change there that moves a picture on the phone raises the app's own suffix.

| Command | Does |
|---|---|
| `npm run build` / `npm run test` | typecheck / Vitest |
| `npm run generate --workspace=@pbbls/stones` | writes the files each app keeps a copy of |
| `npm run golden --workspace=@pbbls/stones` | writes `golden/stones.json` and `golden/births.json` again, only when they were meant to move |
| `npm run golden:jsc --workspace=@pbbls/stones` | checks it and `layout.js` in JavaScriptCore, as on iOS (Mac only) |
| `npm run golden:pictures --workspace=@pbbls/stones -- <folder>` | draws the golden stones; add `signs` for the domains on every matter, `births` for the births in twelve moments, or `density=3` |
| `npm run compare:pictures --workspace=@pbbls/stones -- <web> <port>` | how far a port's pictures are from the web's, inside the stone (Android's stone lab writes them) |
| `npm run check --workspace=@pbbls/stones` | fails when a copy is stale (CI) |

Never edit a copy in an app by hand: change it here, then `generate`.

A change to a shader, a layout or the rule changes every stone. Draw the blog's pictures again (`apps/web/scripts/render-blog-stills.ts`) and look at them.
