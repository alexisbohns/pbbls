# The second look on the phones: handover

**Date:** 2026-12-28. **For:** whoever takes the stones further on iOS or Android.
**Validated:** the nine stones and the eighteen signs, by the maintainer, on a phone. They are decided. The phones follow them; they do not redesign them. Live on the web and, for the signs, in the database since that day (#1924, #1925, #1928).

## One source for each thing

| What | Its only source | How it reaches a phone |
|---|---|---|
| The look of a stone: shaders, tints, cut, light | `packages/stones/src/` | iOS and Android: copied by `npm run generate --workspace=@pbbls/stones` |
| Which stone a pebble gets | `packages/stones/src/rule.ts`, `stone-for.ts` | iOS: inside the generated `layout.js`. Android: **written again in Kotlin** |
| Where veins, cracks and the sign go | `packages/stones/src/concepts/`, `glyph-layout.ts`, `sign.ts` | iOS: inside `layout.js`. Android: **written again in Kotlin** |
| The numbers a port must find | `packages/stones/golden/stones.json` | Read by the tests of both apps |
| A domain's sign | the database: `domains.default_glyph_id` | Read live by every app, old versions included. No app holds a copy |
| The sign to write in the database | `packages/supabase/reference/domain-signs.json` | A migration. A test holds the migration and `golden/signs.json` equal to it |

Two places are not generated, so a change in the engine can leave them behind. A test turns red in each case:

- **Android's layout**, in `core/common/stones/`. `StoneLayoutGoldenTest` and `SignPlacementTest` hold it to the engine.
- **The mean colours** in iOS's `StoneEngineTests.webColours`. They are the web's golden pictures, measured.

## To change a stone, in this order

1. Change `packages/stones/src/`. Never a shader, `layout.js` or `StoneData.kt` in an app.
2. `npm run golden` if the numbers were meant to move, then `npm run generate`, then `npm run android:numbers` (all with `--workspace=@pbbls/stones`).
3. Port the same change to Android's Kotlin layout, in the same pull request.
4. If the look moved, draw the golden pictures and measure `webColours` again.
5. Look at the pictures: `npm run golden:pictures --workspace=@pbbls/stones -- <folder> signs`.

The kept pictures need nothing: their name carries the engine's version, so a new look draws them again.

## What must not change

- The ids `starry-opal` and `onyx` stay, though the stones are now a white opal and a sandstone with seams of opal.
- The coloured cut belongs to the two positive opals. A dark stone's sign is bare broken rock: no gold, no glow.
- One tool and one apparent size for every sign, on every stone.
- "What a day is made of" keeps the first look. Its engine is a frozen copy: never import it, never update it.

## iOS: what is left

The engine is up to date on `main`: shaders, layout, version, tests. No screen shows the stones yet. That is #1900, whose fourth part is #1912.

- [ ] Take `main` into #1912. Git finds no conflict. No drawing work is expected: its screens ask the engine for a picture.
- [ ] Run the full suite after that. The screens' tests have not run with the second look.
- [ ] On an iPhone, signed in: Path, a person's list, a card, the opened pebble, light and dark. The timings in #1912 were measured on the first look: measure the list of 26 stones again.
- [ ] The opened stone's light. The white opal hands its fire from the scattered grains to the veins as the phone tilts. At rest it must look like the web's.
- [ ] Parts 5 and 6 as planned in #1900.

## Android: what is left

The stones are on every screen and the port of the second look is on `main` (#1925). No code is known to be missing.

- [ ] On a real phone, signed in: the same screens, light and dark, and the light of the opened stone. The second look has not been drawn by any Android device yet; only its numbers were tested.
- [ ] Compare the device's pictures with the web's: `npm run compare:pictures --workspace=@pbbls/stones -- <web> <port>`, from the stone lab.

## Both: known and left alone

- The flat shape shown while a stone is drawn has the emotion's full colour. It is stronger than the new stones, most of all before a white opal. If it changes, it changes in `packages/stones/src/outline.ts` and in the web's `silhouette.ts`.
- The engine's births of a stone are not on the phones. They come later, with the ceremonies.
- Six signs were already someone's (a soul, a collection, a profile): education, family, hobbies, self-care, weather, work. Those people keep the old drawing, and the domain has a new one.
- The onboarding offers the eight oldest system signs, so it can still offer an old drawing of those six.
- The sample moments of the debug screens keep the signs they were captured with.
