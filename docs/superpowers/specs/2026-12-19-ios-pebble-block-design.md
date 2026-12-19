# iOS opened page: no verso, a pebble block — design

**Date:** 2026-12-19 · **Surface:** iOS (Android mirrors later, its own issue) · **Status:** draft for approval

Reference mocks: the hosted hub « Le bloc galet » (https://claude.ai/artifact/4rxsiym4Wmp3pRm9bXCy3X), private to the maintainer. Board `boite2/` (round 10, latest version) is the target; `bande2/` and `bande3/` show the bottom band at 2×.

## Intent

The opened moment page (`HeldCardPage`) has carried a recto and a verso since #1135: the object on the recto, the pebble's valence, emotion, stone, domains and collections on the verso, reached by turning the card. The maintainer is dropping the verso. What it showed moves onto the page itself, below the object, as a **pebble block**: a moulded-pulp box with a cell for each part of the pebble.

The block has two jobs:

1. **Show the pebble.** Its stone, emotion, polarity, intensity and domains, at a glance, without a gesture.
2. **Nudge a bare moment to become a pebble.** On a moment that is not a pebble yet, the same box appears empty, each cell asking its question. It replaces today's "Not a pebble yet" block.

Later (not in this change): editing the pebble field by field from the block, and maybe using the same block inside the record flow. The design should not close those doors (see Constraints).

## Goals

- The verso, the turn and every control for it leave the opened page.
- The date moves to the header, between two Liquid Glass buttons.
- Under the object, in this order: sharing, note, voice (as today), collections, the pebble block.
- The pebble block, filled for a pebble and empty for a bare moment, as drawn in `boite2/`.

## Non-goals

- Renaming polarity on web and Android (their own issues).
- Editing from the block. Tapping a cell does nothing in this change, except on a bare moment (below).
- A main + secondary emotion. The emotion cell shows one emotion; its spare room is where the secondary one would go later.
- The "meta" sheet (the moment's metadata and who each thing is shared with). It comes later, from the ⋯ menu.
- Any schema, RPC or stored-value change. The block reads what the page already loads.
- Android. It follows in its own issue once iOS ships.

## Anti-goals

- A block that looks like a form or a settings list. It is an object: pulp, wax, a real stone in its hollow.
- Old-fashioned paper (the round-1 tag was rejected as « vieillotte »).
- A stone "just laid down": the stone always sits in its hollow (écrin).
- A gradient on the emotion colour (rejected as cheap).
- Weight or battery cost: no running animation at rest, no per-frame filters (memory: app weight and battery).

## The page, top to bottom

```
 (‹)   Sam. 12 déc. 2026 · 20:30   (⋯)        header: two Liquid Glass buttons, date centred
        [ the object: photo, print, tag… ]    unchanged, but no turn, no flip
 ⚇ CONNEXIONS                                 sharing: glyph + grade, no sentence
 Première fois qu'on tient le refrain…        note (when there are words)
 [ voice ]                                    voice (when there is one)
 ◆ Le groupe   ◆ Automne 2026                 collections (when any)
 ┌──────────────┬──────────────┐
 │              │ ÉMOTION      │
 │   (stone in  │ joie         │
 │    its       ├──────────────┤
 │    hollow)   │ DOMAINES     │
 │              │ (◉)  (◉)     │
 │              │ loisirs amitié│
 ├──────────────┼──────────────┤
 │ POLARITÉ  ⌒  │ INTENSITÉ    │
 │ positif   ─• │ de l'année   │
 │           ⌄  │      ▬ ▮ Π   │
 └──────────────┴──────────────┘
 [ En faire un galet ]                        bare moment only
```

### Header

- ‹ back on the left, ⋯ on the right, both the app's standard iOS header buttons (Liquid Glass, as the other pushed screens draw them).
- Between them, centred, the moment's date and time on one line (« Sam. 12 déc. 2026 · 20:30 »), in the locale's format.
- The public pebble's Share button (today a third button in `CardTopBar`) moves into the ⋯ menu, so the header keeps exactly two buttons.

### The object

Unchanged in look. It no longer turns: no tap-to-turn, no drag-to-turn, no `CardTurnModel`, no `FaceMiniature`, no verso focus. The completion print (`MarkPrint`) that lands a pebble's mark on a bare moment's object stays.

### Sharing row

Where the date row was. The visibility glyph and its grade in small caps (« CONNEXIONS », « PRIVÉ », « PUBLIC »), nothing else. The explanation sentence goes (it will live in the meta sheet). VoiceOver still reads label + explanation. A bare moment has no visibility today, so it shows no sharing row.

### Collections

The collections the pebble belongs to, as one line of marks + names (the collection band's content, laid flat on the page). Hidden when there are none.

### The pebble block

A moulded-pulp box (paper-pulp texture, pressed edges, cells hollowed into it). Two equal columns, three cells:

- **Left, two rows tall: the stone.** The pebble's real stone (`VersoStone`'s rendering) resting in an oval hollow, centred. No label.
- **Right top: Émotion.** Label, then the emotion's name.
- **Right middle: Domaines.** Label, then one wax seal per domain in its round hollow, the domain's name under each seal. iOS caps a pebble at three domains; a pebble from another surface with more wraps its seals onto a second row and the box grows taller, seals keep their size. *(Builder's call.)*
- **Bottom band, two equal halves:**
  - **Polarité.** Label, the value under it; on the right, the three polarity curves stacked: positive on top (a smooth bell), neutral in the middle (a flat line with a dot), negative at the bottom (a sharp V). The chosen one is inked, the other two are blind (pressed into the pulp, no ink).
  - **Intensité.** Label, the value under it; on the right, three figures on a pressed ground line: a flat pebble (small), a standing menhir (medium), a dolmen (large), drawn from the Path rail's stone vocabulary (`DolmenMark`/`CairnMark` build from `FlatStone`). The chosen one is inked, the other two blind.

**One grammar in every cell:** the label in small caps at the top left; the value right under it, in **Ysabeau italic, lowercase**, same size and place everywhere. Domain names follow the same italic, smaller, under each seal.

**One colour.** The emotion's colour, flat, darkened enough to read as ink on the pulp (mock: joie #A3385C, inquiétude #5F4F85, both above 4.5:1 on the pulp). It inks the emotion's name, the chosen polarity curve and the chosen intensity figure. Every other value is plain ink. The emotion palette already carries a `dark_color`; whether it passes on the pulp as is, or the ink is derived from it, is the builder's call, checked for contrast.

**Wax seals.** Burnt-sienna wax: an irregular poured edge (each domain's slightly different, seeded by the domain), a raised rim from the press, a flat face with the domain's glyph pressed in, soft light from the top left. The mock uses SVG lighting filters; the native version is drawn once and cached (see Constraints).

### Values and words

| Cell | Filled | Empty (bare moment) |
|---|---|---|
| Émotion | the emotion's name, lowercase | « laquelle ? » |
| Domaines | each domain's name under its seal | « lesquels ? » under the label, three empty hollows |
| Polarité | « positif » · « neutre » · « négatif » | « quel sens ? » |
| Intensité | « du jour » · « de la semaine » · « du mois » | « de quand ? » |
| Stone | the stone | an empty hollow, « Une pierre » in blind italic |

The intensity scale is unchanged: small / medium / large still mean day / week / month (the mock's « de l'année » was a slip, corrected by the maintainer). English: « of the day » · « of the week » · « of the month ».

**Polarity is renamed everywhere on iOS.** « Creux » and « Temps fort » (EN "Lowlight", "Highlight") become « négatif » / « positif » (EN "negative" / "positive"), « neutre » stays. That covers every iOS string that names a polarity: the record flow's picker, the stones' VoiceOver descriptions, any lockup or label left after the verso goes. Stored values (`lowlight`/`neutral`/`highlight`) do not change. Web and Android rename in their own issues.

### The bare moment

The same box, every cell empty: blind hollows, blind figures, the italic questions in a muted ink. Under the box, the « En faire un galet » button (today's "Make it a pebble"), which opens the same completion flow as today. Tapping anywhere on the empty box does the same. The D14 draft case keeps its "Continue" wording on that button, with its « You started this » kicker just above it. D14's « Add a few words » stays where it is today, in place of the note while the moment has none. "Not a pebble yet" and its block go. *(Builder's call, made while writing: nothing D14 shipped is dropped.)*

### When a completion lands

`MarkPrint` lands the mark on the object as today; then the empty box crossfades into the filled one, the same cheap crossfade the blocks use today. No per-cell animation. VoiceOver moves focus to the pebble block and announces it (« Ton galet », replacing `CardStrings.versoHeading`). *(Builder's call.)*

## Constraints

- **The four signs of a pebble stay** (shape, colour, glyph, dark/luminous side): the stone in the hollow is the real stone, never a stamp of it beside it.
- **No red.** The emotion ink is the emotion's own colour; error states keep the app's orange.
- **Accessibility.** Each cell is one VoiceOver element reading label + value (« Polarité, positif »); the blind figures are decorative. Values meet 4.5:1 on the pulp. Dynamic Type grows the values; the box grows in height rather than truncating.
- **Weight.** The pulp texture, the hollows and the wax seals are drawn in code or as small assets, rendered once (cached per domain for the seals), with nothing animating at rest. No per-frame Core Image filter.
- **Dark appearance.** The page follows the app's dark palette; the pulp needs a dark variant (a darker, cooler pulp with the same hollows). No mock exists for it yet: the builder proposes one in the first part and the maintainer validates it on a render.
- **Future editing.** Each cell is its own view with a clear value and an empty state, so making a cell tappable later is a local change.
- **Cross-surface.** No data contract changes; the Android mirror reuses the same words and grammar.

## Approaches considered

1. **The box from the card-models exploration (chosen).** The moulded-pulp specimen box (K3, then P1) with cells. The maintainer picked it at round 2 and shaped it over rounds 3–10.
2. **A fiche or colophon** (round 1, F3 « fiche scellée », K4 page nue). Lighter, but reads as a record sheet; the maintainer kept the box.
3. **Keep the verso and add a summary row.** Rejected at the start: the maintainer wants the turn gone.

## What leaves the codebase

**A stone press on the Path opens the page like a slot press.** The stone is leaving the Path, so it keeps no meaning of its own: the face plumbing goes with the verso (`CardFace`, `HeldCardRequest.face`, the face in `SpineOpen`, `HeldCardHostModel.committedFace`, the face in the saved snapshot, and the stone-press special cases in `CardFlight.opensFlying` / `heldCardFlies`).

The verso and the turn: `CardVerso`, `VersoStack`/`VersoFrame`, `CardTurnModel`, `CardTurnEffect`, `CardTurnMotion`, `TurnPanFallback`, `TurnGeometry`, `TurnSettle`, `FaceMiniature`, `FaceStack`, `TurnControl`, the `.date` page block and `PageBlock.place`, the verso focus, `PrintStart.endFace` and the restore cut-short tied to the face. The builder confirms each has no other caller before deleting; anything still used elsewhere (e.g. `ValenceLockup`, `PostmarkRow`, `CollectionBand`) stays.

## Left to the builder

- How the stack splits into parts (header, page order and verso removal, the block filled, the block empty, the dark pulp).
- The exact metrics of the box at phone width (the mock: 342 pt wide, 64 pt bottom band, 37 pt seal hollows, 13 pt values).
- How the seals and pulp are drawn natively, within the weight constraint.
- Renders through `ios-renders.yml` for the pebble and bare cases, light and dark, compared side by side with `boite2/`.

## Decisions taken with the maintainer

- Drop the verso and the turn; date in the header between two Liquid Glass buttons; sharing row without a sentence; collections between the note and the block; the empty block replaces "Not a pebble yet".
- The box (P1, moulded pulp), its 50/50 grid, one grammar per cell (small-caps label, Ysabeau italic value), one flat emotion ink, wax seals with names under each, no stone label.
- Polarity: three stacked curves (smooth bell / line with a dot / sharp V). Intensity: flat pebble / menhir / dolmen on a ground line.
- A stone press opens like a slot press (the stone is leaving the Path).
- Intensity keeps day / week / month.
- « Creux » / « Temps fort » are renamed « négatif » / « positif » across iOS.
