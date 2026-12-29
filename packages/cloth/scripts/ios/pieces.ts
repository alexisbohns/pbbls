/**
 * The approved pictures' recipes as the pieces the engine is asked for, to hold
 * the iPhone's script to them without a browser. A name is given a width of
 * `LETTER` points a letter: only a font measures it truly, and the app has it.
 */
import { rowOf } from "../../src/row"
import type { Band, Patch, Piece, Tongue } from "../../src/types"
import { COVER, sand, SIX, tongue, TWELVE, type BandRecipe } from "../pictures-set"

const LETTER = 9
const END = 26
const SCREEN = 393
/** The strip of the names, around their baseline: as `pictures-page.ts` gives it. */
const ABOVE = 18
const STRIP = 26

function bandOf({ people, width, height, centre, side, gap, ends, baseline }: BandRecipe): Band {
  const row = rowOf({ widths: people.map(({ name }) => name.length * LETTER), side, gap, end: END, viewport: width ?? SCREEN })
  const marks = people.map(({ sewn }, i) => ({ x: row.centres[i], side, strokes: sewn }))
  return { kind: "band", width: row.width, height, centre, ends, marks, names: { top: baseline - ABOVE, height: STRIP } }
}

const endOf = (end: Tongue["end"]): Tongue => ({ kind: "tongue", end })

/** The five pictures of cotton, each with whether it is the night's. */
export const COTTON: ReadonlyArray<readonly [name: string, piece: Piece, night: boolean]> = [
  ["cover", bandOf(COVER), false],
  ["six", bandOf(SIX), false],
  ["six by night", bandOf(SIX), true],
  ["round tongue", endOf("round"), false],
  ["split tongue by night", endOf("split"), true],
]

const patch: Patch = tongue("round").patch

/** Everything a plan is timed on. */
export const TIMED: ReadonlyArray<readonly [name: string, piece: Piece, night: boolean]> = [
  ...COTTON,
  ["twelve", bandOf(TWELVE), false],
  ["patch", patch, false],
  ["small patch", { ...patch, radius: 30 }, false],
  ["light month", sand("leger"), false],
  ["ordinary month", sand("type"), false],
  ["full month", sand("charge"), false],
]
