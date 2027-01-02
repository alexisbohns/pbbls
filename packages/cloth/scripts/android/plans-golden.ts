/**
 * What `planOf` answers, for Android's own layout to be held to:
 * `golden/plans.json`.
 *
 * - `pieces`: what is asked, by name, in the shapes of `src/types.ts`.
 * - `plans`: one a line, a piece at a density, by day or by night: every piece
 *   at all six, but each patch at one of them in turn. Numbers are rounded to
 *   five decimals. `perPoint` is a column's `uPerPoint`, and the
 *   density for the sand. `thread` and `outline` are places in the two lists
 *   below, since neither changes with the density or the night.
 * - `threads`: a thread table, whole (`floats`) for the pieces of `WHOLE`, and
 *   elsewhere its `first` and `last` rows and `sums`, the sum down each of its
 *   `4 * width` columns of floats.
 * - `outlines`: the edges of the patches, whole.
 */
import inputs from "../../golden/inputs.json"
import { LETTERING } from "../../src/lettering"
import { planOf, type Plan } from "../../src/plan"
import { rowOf } from "../../src/row"
import { widthOfName } from "../../src/thread"
import type { Band, Drawing, Ground, Patch, Piece, RGB, RingPebble, Shape, Stitch, ThreadSet } from "../../src/types"

/** Pieces whose thread table is written whole: drawings, a patch and the stones. */
const WHOLE = new Set(["band of 1", "patch pebble 4", "sand type"])

const LOOKS = [2, 2.625, 3].flatMap((density) => [false, true].map((night) => ({ density, night })))

const PEOPLE = Object.values(inputs.people)
const NAMES = ["Mara", "Alexandre", "Grand-Maman", "Elio", "Béa", "Bruno", "Zoé", "Øystein", "D’Arcy", "Łukasz", "Inès", "Ελένη"]
const STITCHES: readonly Stitch[] = ["back", "stem", "satin"]
const GOLD: RGB = [214, 166, 74]
const DUO: readonly RGB[] = [[238, 224, 198], [70, 100, 132]]

interface Person {
  name: string
  strokes: Drawing
  stitch?: Stitch
}

/** People along a band, their names sewn under their drawings, as a phone lays them out. */
function band(people: readonly Person[], size: { height: number; centre: number; side: number; ends: boolean; letters?: number }): Band {
  const { height, centre, side, ends, letters } = size
  const widths = people.map(({ name }) => widthOfName(name, letters ?? 17) ?? name.length * 9)
  const row = rowOf({ widths, side, gap: 26, end: 26, viewport: 393 })
  return {
    kind: "band",
    width: row.width,
    height,
    centre,
    ends,
    marks: people.map(({ strokes, stitch }, i) => ({ x: row.centres[i], side, stitch: stitch ?? "back", strokes })),
    names: {
      top: height - 20 - LETTERING.baseline,
      height: LETTERING.strip,
      texts: people.map(({ name }, i) => ({ text: name, x: row.centres[i], ...(letters && { size: letters }) })),
    },
  }
}

const many = (count: number): Person[] =>
  Array.from({ length: count }, (_, i) => ({ name: NAMES[i % NAMES.length], strokes: PEOPLE[i % PEOPLE.length], stitch: STITCHES[i % STITCHES.length] }))

/** The nine difficult drawings in one stitch, without names. */
const hard = (stitch: Stitch): Band => ({
  kind: "band",
  width: 592,
  height: 100,
  centre: 50,
  ends: false,
  marks: Object.values(inputs.hard).map((strokes, i) => ({ x: 40 + i * 64, side: 48, stitch, strokes })),
  names: null,
})

function patches(): Array<readonly [string, Patch]> {
  const shapes: readonly Shape[] = ["round", "pebble", "pentagon", "hexagon", "shield"]
  const threads: readonly ThreadSet[] = ["garance", "sapin", "nuit", "ocre", "prune", "ecru", "ciel", "rose", "encre"]
  const grounds: readonly Ground[] = ["rays", "plain", "chevrons", "waves"]
  const all = shapes.flatMap((shape) =>
    ([1, 2, 3, 4] as const).flatMap((stitching) =>
      [null, stitching % 2 ? [GOLD] : DUO].map((scallop) => ({ shape, stitching, scallop })),
    ),
  )
  return all.map(({ shape, stitching, scallop }, i) => [
    `patch ${shape} ${stitching}${scallop ? " scalloped" : ""}`,
    {
      kind: "patch",
      radius: 60,
      shape,
      threads: threads[i % threads.length],
      ground: grounds[i % grounds.length],
      stitching,
      scallop,
      // One small drawing for all, so their thread tables are few; a long one for the table written whole.
      strokes: shape === "pebble" && stitching === 4 && !scallop ? inputs.people.mara : inputs.people.toi,
    },
  ])
}

function pieces(): Array<readonly [string, Piece]> {
  const six = { height: 146, centre: 76, side: 54, ends: false }
  const month = (name: keyof typeof inputs.months): Piece => ({ kind: "sand", side: 361, pebbles: inputs.months[name].pebbles as RingPebble[] })
  return [
    ["band of 1", band(many(1), six)],
    ["band of 2", band(many(2), { height: 112, centre: 43, side: 52, ends: true })],
    ["band of 5", band(many(5), { height: 112, centre: 31, side: 36, ends: true, letters: 13 })],
    ["band of 12", band(many(12), six)],
    ...STITCHES.map((stitch) => [`hard ${stitch}`, hard(stitch)] as const),
    // A name left to the font, one that leaves nothing to sew, and bare cloth.
    ["band with a name that cannot be sewn", band([{ name: "Mara", strokes: PEOPLE[0] }, { name: "李娜", strokes: null }, { name: " ", strokes: PEOPLE[1] }], six)],
    ["tongue round", { kind: "tongue", end: "round" }],
    ["tongue split", { kind: "tongue", end: "split" }],
    ...patches(),
    ["patch without a drawing", { kind: "patch", radius: 30, shape: "hexagon", threads: "ciel", ground: "rays", stitching: 3, scallop: null, strokes: null }],
    ["sand leger", month("leger")],
    ["sand type", month("type")],
    ["sand charge", month("charge")],
    ["sand of nothing", { kind: "sand", side: 361, pebbles: [] }],
  ]
}

const round = (value: number): number => Math.round(value * 1e5) / 1e5
const rounded = (value: unknown): unknown => {
  if (typeof value === "number") return round(value)
  if (Array.isArray(value) || value instanceof Float32Array) return Array.from(value as ArrayLike<unknown>, rounded)
  if (value && typeof value === "object") return Object.fromEntries(Object.entries(value).map(([key, one]) => [key, rounded(one)]))
  return value
}

function threadOfPlan({ width, height, floats }: NonNullable<Plan["thread"]>, whole: boolean) {
  if (whole) return { width, height, floats }
  const row = width * 4
  const sums = Array.from({ length: row }, (_, column) => Array.from({ length: height }, (_, i) => floats[i * row + column]).reduce((a, b) => a + b, 0))
  return { width, height, first: floats.subarray(0, row), last: floats.subarray((height - 1) * row), sums }
}

/** A list without repeats: `place` gives where a value lies in it, adding it if it is new. */
function shelf() {
  const lines: string[] = []
  const place = (value: unknown): number => {
    const line = JSON.stringify(rounded(value))
    const at = lines.indexOf(line)
    return at >= 0 ? at : lines.push(line) - 1
  }
  return { lines, place }
}

export function plansGolden(): Buffer {
  const asked = pieces()
  const threads = shelf()
  const outlines = shelf()
  let turn = 0
  const plans = asked.flatMap(([name, piece]) =>
    // The patches are many and differ in what they are, not in how they are looked at.
    (piece.kind === "patch" ? [LOOKS[turn++ % LOOKS.length]] : LOOKS).map((look) => {
      const plan = planOf(piece, look)
      const { material, width, height, pad, columns, uniforms, thread, outline, unsewn } = plan
      return JSON.stringify(
        rounded({
          piece: name,
          ...look,
          material,
          width,
          height,
          pad,
          perPoint: material === "sand" ? look.density : uniforms[0].uPerPoint,
          columns,
          uniforms,
          thread: thread && threads.place(threadOfPlan(thread, WHOLE.has(name))),
          outline: outline && outlines.place(outline),
          unsewn,
        }),
      )
    }),
  )
  // The pieces are what is asked: they are written to the letter, not rounded.
  const named = asked.map(([name, piece]) => `${JSON.stringify(name)}:${JSON.stringify(piece)}`)
  const list = (lines: readonly string[]) => lines.join(",\n")
  return Buffer.from(`{"pieces":{\n${list(named)}\n},\n"plans":[\n${list(plans)}\n],\n"threads":[\n${list(threads.lines)}\n],\n"outlines":[\n${list(outlines.lines)}\n]}\n`)
}
