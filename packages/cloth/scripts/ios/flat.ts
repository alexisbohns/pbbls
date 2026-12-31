/**
 * What the flat cloth is drawn from while a picture is awaited. Every size is
 * asked of the engine, never written again here. `flat-swift.ts` writes them for
 * the iPhone's first frame, and `clothFlat` answers with the same.
 */
import { SIGN_SIDE } from "@pbbls/stones/sign"
import { CLOTH, THREAD_SETS } from "../../src/colours"
import { OUTLINE_STEPS, STITCHES } from "../../src/limits"
import { outlineTable } from "../../src/outline"
import { patchPen, planOf, unit, type Look } from "../../src/plan"
import { threadOf, threadRadius } from "../../src/thread"
import type { Drawing, Patch, Piece, Shape, ThreadSet } from "../../src/types"

const LOOK: Look = { density: 1, night: false }

/** Colours as red, green and blue from 0 to 1. */
export interface FlatColours {
  cloth: number[]
  thread: number[]
  /** The names on cotton. Null on a patch, which has none. */
  names: number[] | null
  hem: number[]
}

/**
 * What the weave and the light leave of a thread's own colour, as a share of it. Set by eye beside the
 * drawn pictures, from their mean colours, so that nothing jumps when one takes the flat cloth's place.
 * `ClothFlatTests` holds them to the pictures.
 */
const LEFT = {
  day: { cotton: { cloth: 1, thread: 0.66 }, patch: { cloth: 0.96, thread: 0.9, hem: 0.87 } },
  night: { cotton: { cloth: 0.87, thread: 0.66 }, patch: { cloth: 0.83, thread: 0.78, hem: 0.75 } },
}
/** The cotton's thread shines: this much white is added to it. */
const SHINE = { day: 0.2, night: 0.08 }

const times = (colour: readonly number[], share: number, white = 0) => colour.map((c) => c * share + white)

export function cottonColours(night: boolean): FlatColours {
  const light = night ? "night" : "day"
  const { cloth, thread, names, hem } = CLOTH[light]
  const [dark, pale] = [unit(cloth.dark), unit(cloth.light)]
  const left = LEFT[light].cotton
  return {
    cloth: times(dark.map((c, i) => (c + pale[i]) / 2), left.cloth),
    thread: times(unit(thread), left.thread, SHINE[light]),
    names: times(unit(thread), left.thread * names, SHINE[light] * names),
    hem: unit(hem),
  }
}

export function patchColours(threads: ThreadSet, night: boolean): FlatColours {
  const { cloth, border, drawing } = THREAD_SETS[threads]
  const left = LEFT[night ? "night" : "day"].patch
  return { cloth: times(unit(cloth), left.cloth), thread: times(unit(drawing), left.thread), names: null, hem: times(unit(border), left.hem) }
}

/** The same for the colours of a scallop, which come with the piece. */
export const scallopLeft = (night: boolean): number => LEFT[night ? "night" : "day"].patch.hem

/** One point of the edge for this many steps of the shader's table. */
const EVERY = 8

/** A patch's edge, clockwise from the right, as shares of its radius: the same whatever the radius. */
export function edgeOf(shape: Shape, scallop: boolean): number[] {
  const table = outlineTable(shape, 1, scallop)
  return Array.from({ length: OUTLINE_STEPS / EVERY }, (_, i) => table[i * EVERY * 4])
}

/** Where the lobes of a scallop meet, in turns from the right, clockwise. The first is where the one at the top begins. */
export function scallopOf(shape: Shape): number[] {
  const [scalloped, plain] = [outlineTable(shape, 1, true), outlineTable(shape, 1, false)]
  const depth = Array.from({ length: OUTLINE_STEPS }, (_, i) => scalloped[i * 4] / plain[i * 4])
  // Its edge is nearest to the middle there.
  const cuts = depth.flatMap((far, i) => (far < depth[(i + OUTLINE_STEPS - 1) % OUTLINE_STEPS] && far <= depth[(i + 1) % OUTLINE_STEPS] ? [i / OUTLINE_STEPS] : []))
  const top = cuts.filter((turn) => turn < 3 / 4).length - 1
  return [...cuts.slice(top), ...cuts.slice(0, top)]
}

/** A drawing as it is sewn, in points from the cloth's corner. */
export interface Sewn {
  x: number
  y: number
  halfWidth: number
  halfHeight: number
  /** Half the width of its thread. */
  pen: number
}

/** Where the engine puts each drawing of a piece. */
export function sewnIn(piece: Piece): Sewn[] {
  if (piece.kind === "sand") return []
  const { pad, uniforms } = planOf(piece, LOOK)
  const found = new Map<number, Sewn>()
  for (const { uMarks, uPens } of uniforms) {
    const [marks, pens] = [uMarks as number[], uPens as number[]]
    // A drawing two columns share is in both: its row tells it. The names are thread too, and no drawings.
    for (let i = 0; i < marks.length; i += 4) {
      if (pens[i + 3] === STITCHES.name.code) continue
      found.set(pens[i], { x: marks[i] - pad, y: marks[i + 1] - pad, halfWidth: marks[i + 2], halfHeight: marks[i + 3], pen: pens[i + 2] })
    }
  }
  return [...found.values()]
}

const SQUARE: Drawing = [{ d: "M0,0 L200,0 L200,200 L0,200 Z", width: 1 }]
const LINE = { d: `M0,0 L${SIGN_SIDE},0`, width: 1 }

const patchOf = (shape: Shape, stitching: Patch["stitching"]): Patch => ({
  kind: "patch", radius: 100, shape, threads: "ecru", ground: "plain", stitching, scallop: null, strokes: SQUARE,
})
const extent = (strokes: Drawing, room: number, axis: 0 | 1): number =>
  Math.max(0, ...(threadOf(strokes, room)?.ends ?? []).filter((_, i) => i % 2 === axis).map(Math.abs))

/** The room around a cloth, where its shadow falls, in points. */
export const padOf = (piece: Piece): number => planOf(piece, LOOK).pad

/** How a drawing is sewn, on any cloth. */
export const sewing = () => ({
  /** A drawing's longest side, as it was drawn, under which it does not fill its room. */
  small: (10 * 100) / (2 * extent([{ d: "M0,0 L10,0", width: 1 }], 100, 0)),
  /** Radius of a dot, as a share of the drawing's longest side. */
  dot: extent([LINE, { d: `M${SIGN_SIDE / 2},0 Z`, width: 6 }], SIGN_SIDE, 1) / SIGN_SIDE,
})

/** Half a thread's width: a share of the mark's side or of the patch's radius, within limits. */
export const pens = () => ({
  cotton: { share: threadRadius(60) / 60, least: threadRadius(0), most: threadRadius(1e6) },
  stitches: { back: STITCHES.back.width, stem: STITCHES.stem.width, satin: STITCHES.satin.width },
  patch: { share: patchPen(1e6) / 1e6, least: patchPen(0) },
})

/** The room of a patch's drawing by stitching, and how far under the middle it is sewn by shape, as shares of the radius. */
export const patchRoom = (stitching: Patch["stitching"]): number => (2 * sewnIn(patchOf("round", stitching))[0].halfWidth) / 100
export const patchDrop = (shape: Shape): number => (sewnIn(patchOf(shape, 4))[0].y - 100) / 100
