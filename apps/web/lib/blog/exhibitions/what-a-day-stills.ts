/**
 * The still pictures of "What a day is made of": what stands in each stone's
 * place before the script runs, and when the stones cannot be drawn live.
 *
 * Derived from the page's own data, so a picture cannot drift from its stone.
 * Files go in `public/blog/what-a-day-is-made-of/`, drawn by
 * `scripts/render-blog-stills.ts`:
 * - `stone` and `stage`: a square, 1.5 times `px` on each side (the canvas's own
 *   extent), at 2x, day, no lean, transparent ground, the stone centred.
 * - `close`: the window `crop` alone, `px * crop.width / 2` CSS px wide, at 2x.
 * - `refused`: as `stone`, drawn with the refused concept from the atelier.
 */
import {
  ANNOTATED,
  ARRIVALS,
  BOARD,
  CLOSE_VIEWS,
  HERO_STONES,
  HOME_STONE,
  LAYER_STONE,
  LAYERS,
  LEAN_STONES,
  REFUSED,
  SIZE_STONE,
} from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor, MIXES, POLARITIES } from "@/lib/blog/exhibitions/first-look/rule"
import type { StoneCrop } from "@/lib/blog/exhibitions/first-look/types"
import { FINISHED_STAGE, refusedFile, stillFile } from "./still-files"
import type { ExhibitStone, Still } from "./types"

/** The sizes the board shows its large, medium and small stones at, on a wide screen. */
const BOARD_PX = [180, 112, 74] as const

function still(
  stone: ExhibitStone,
  px: number,
  extra: { stage?: number; crop?: StoneCrop } = {},
): Still {
  const { crop } = extra
  const stage = extra.stage === FINISHED_STAGE ? undefined : extra.stage
  const kind = stage !== undefined ? "stage" : crop ? "close" : "stone"
  return { file: stillFile(stone, extra), kind, material: materialFor(stone), stone, px, stage, crop }
}

/** A close view's `px` is the size of the whole stone behind a window `side` CSS px wide. */
const close = (stone: ExhibitStone, crop: StoneCrop, side: number) =>
  still(stone, Math.round((side * 2) / crop.width), { crop })

const all: Still[] = [
  ...HERO_STONES.map((hero) => still(hero.stone, hero.wide.s)),
  still(HOME_STONE, 360),
  ...POLARITIES.flatMap((polarity) =>
    MIXES.flatMap((mix) => BOARD[polarity][mix].stones.map((stone, i) => still(stone, BOARD_PX[i]))),
  ),
  ...LAYERS.map((_, stage) => still(LAYER_STONE, 420, { stage })),
  ...LAYERS.flatMap(({ crop }, stage) =>
    crop ? [still(LAYER_STONE, Math.round((96 * 2) / crop.width), { stage, crop })] : [],
  ),
  close(ANNOTATED.stone, ANNOTATED.crop, 560),
  ...CLOSE_VIEWS.map((view) => close(view.stone, view.crop, 362)),
  ...LEAN_STONES.map((stone) => still(stone, 420)),
  still(SIZE_STONE, 250),
  ...ARRIVALS.flatMap((arrival) => (arrival.standIn ? [still(arrival.standIn.stone, 300)] : [])),
  ...REFUSED.map(
    ({ concept, material, stone }): Still => ({
      file: refusedFile(concept),
      kind: "refused",
      material,
      stone,
      px: 240,
      refused: concept,
    }),
  ),
]

/** One entry per distinct picture, drawn at the largest size the page shows it. */
export const WHAT_A_DAY_STILLS: readonly Still[] = [
  ...all
    .reduce((byFile, entry) => {
      const known = byFile.get(entry.file)
      if (!known || known.px < entry.px) byFile.set(entry.file, entry)
      return byFile
    }, new Map<string, Still>())
    .values(),
]
