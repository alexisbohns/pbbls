# The Karma scale

**Status:** approved by the maintainer on 2026-12-29. Lines marked *(proposed)* were the writer's suggestions, accepted with the whole; the others are the maintainer's own choices or existing rules.

## Why

Karma is earned on pebbles and spent on glyphs. The embroidered patch adds a second thing to buy: its colours. Prices cannot be set one by one, so this sets the whole scale: what earns, how much, and what each thing costs.

## Rules that hold

- Karma is never sold for money. Donations are thanked with a scalloped border, not with Karma.
- A pause costs nothing: no streak, no expiry, nothing lost by staying away.
- Length never counts, for a text or for a voice note.
- There is no cap on what can be earned.
- Milestones for quantity are rewarded.

The last two soften the starting rule that Karma must not reward writing more for its own sake. Without a cap, someone who records more earns more. What limits it: the length and richness of a pebble are not paid, and each milestone is worth less per pebble than the one before *(proposed)*.

## What earns

### A pebble

| | Karma |
|---|---|
| Pebble completed | 4 |
| Told, by a text or a voice note | +1, once even with both |

A pebble earns 4 or 5. People, photos, domains, cards and a second emotion earn nothing. A moment without a pebble earns nothing, as today.

Today a pebble earns 2, plus 1 each for a text, a person and a photo; a voice note earns nothing.

- **Told later:** adding a text or a voice note to a completed pebble earns the missing 1.
- **Edits only add** *(proposed)*: removing the text or the voice note takes nothing back. Today it does.
- **Deletion:** deleting a pebble takes back what it earned, as today. The balance may go below zero, which only blocks buying.

### Pebble milestones *(amounts proposed)*

| Pebbles | 10 | 25 | 50 | 100 | 250 | 500 | 1,000 and every 500 after |
|---|---|---|---|---|---|---|---|
| Karma | 10 | 15 | 25 | 50 | 75 | 100 | 150 each |

### Glyph milestones *(proposed)*

| Glyphs drawn | 10 | 25 | 50 | 75 | 100 |
|---|---|---|---|---|---|
| Glyphs sold | 1 | 5 | 10 | 25 | 50 |
| Karma | 10 | 15 | 25 | 25 | 25 |

A sale still pays its creator the full price of the glyph.

### One-time rewards

- **Blue pebble** (the first five discoveries): 25, the price of a first glyph *(proposed)*. Today 0.
- **The six firsts**: 50, unchanged.
- **Every emotion** and **every domain**: 50 each, still switched off.
- Single firsts (first person, first glyph, first of an emotion…) stay at 0.

## What it costs *(proposed)*

| | Karma |
|---|---|
| Glyph from the market | 25 by default, unchanged; each price stays editable in the admin |
| Patch colours `garance`, `nuit`, `ecru` | free |
| Patch colours `sapin`, `ocre`, `prune`, `ciel`, `rose`, `encre` | 50 each, 300 for all six |
| Patch shapes, all five | free |

The three free sets give one warm, one dark and one light patch, and `garance` is already the fallback. Selling shapes stays an idea for later.

A colour is bought once and kept. Nobody else sees a balance.

## What it gives

These are **estimates**, not measurements: no user data was read. They cover the first year, pebble milestones included, one-time rewards and glyph milestones left out.

| Profile | Pebbles a month | Share told | Karma a month | A glyph every | A colour every | All six colours |
|---|---|---|---|---|---|---|
| Light | 4 | 55% | 20 | 5 weeks | 2.5 months | 15 months |
| Regular | 12 | 80% | 66 | 12 days | 3 weeks | 4.5 months |
| Heavy | 30 | 90% | 162 | 5 days | 9 days | 2 months |

The heavy profile earns about eight times the light one, against ten today.

## Moving to the new scale *(proposed)*

- Nothing already earned is taken back, and past pebbles are not recalculated in one go.
- Editing an old pebble brings it up to the new scale if it earned less, and never lowers it.
- Milestones and the blue pebble already reached are paid once, when the scale goes live. Otherwise the earliest users would be the only ones never paid for them.
- The Karma guide gets a new text. It promises that Karma "will count toward a printed book of your year": that sentence goes until the book is decided.

## Approaches

1. **Simple scale** *(chosen)*: 4, or 5 when told. One sentence explains it, speaking is worth writing, and naming someone or showing a photo is never paid. It also partly answers the open question of paying for disclosure (SAF-02): only telling still pays, by 1.
2. **Everything counts**: 2, plus 1 each for text, voice, person and photo. Closest to today, but keeps paying for disclosure.
3. **Monthly cap**: 5 per pebble, ten paid pebbles a month. Rejected by the maintainer: no cap.

## For the builder

- `compute_karma_delta` holds the formula, and `complete_pebble` and `set_moment_souls` settle it. They compare the new amount with the sum already in the ledger, so changing the formula alone would lower some old pebbles on their next edit: the settlement must only add.
- `compute_karma_delta` does not know about voice notes. Those are written by `save_moment`, so check that telling a completed pebble later is settled on that path too.
- `apps/web/lib/data/karma.ts` mirrors the formula and changes with it. The apps also print "+1 karma" hints (on iOS in `RecordMomentStep` and `CompleteRicherStep`): keep them only beside a text or a voice note, and check Android and the web for the same.
- Achievement rewards are read at unlock and never paid afterwards, so paying past milestones needs its own one-time step, safe to run twice.
- Patch prices go in `patch_threads`; `buy_patch_thread` follows the glyph purchase.

## Not included

App code, migrations, the printed book, selling shapes, new things to buy, and what each glyph costs today (live prices were not checked).
