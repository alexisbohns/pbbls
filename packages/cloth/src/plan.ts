/** Everything a drawing needs, worked out before any pixel: its size, its columns, and what its shaders receive. */
import { CLOTH, THREAD_SETS } from "./colours"
import { LETTERING, NAME } from "./lettering"
import { MAX_MARKS, MAX_SCALLOP, OUTLINE_STEPS, STITCHES, STONES_A_ROW } from "./limits"
import { lobesOf, outlineTable } from "./outline"
import { ringOf } from "./ring"
import { threadOf, threadOfName, threadRadius, type Thread } from "./thread"
import { TONGUES } from "./tongue"
import type { Band, Drawing, Ground, Patch, Piece, RGB, Sand, Shape, Tongue } from "./types"

/** Numbers by uniform, arrays flat: what the stones' `packer` takes. */
export type Uniforms = Readonly<Record<string, number | readonly number[]>>

export interface Column {
  x: number
  width: number
  drawn: { x: number; width: number; height: number }
  /**
   * The part of the names this column reads, which the renderer has written into `tNames`. In whole pixels of the
   * picture at twice its density, as `drawn`: a place in the band, in points, falls at
   * `(place + pad) * 2 * density - (x, y)`. Null without names.
   */
  letters: { x: number; y: number; width: number; height: number } | null
}

export interface Plan {
  /** Drawn first into two targets, then lit. The sand has the one pass, `sand`, and no columns to share. */
  material: "cotton" | "patch" | "sand"
  /** The picture, in pixels, and the empty room around the cloth in points: 12, 10 for a patch, 0 for the sand. */
  width: number
  height: number
  pad: number
  /** Side by side, in the picture's pixels. `drawn` is with the 4 points it shares, at twice the density (the sand: at the density). */
  columns: readonly Column[]
  /** One a column. */
  uniforms: readonly Uniforms[]
  /**
   * The texture `tThread`, `rgba32f`. For cloth, two rows a mark: its segments' ends, then the way along them. For the
   * sand, one texel a stone (x, y, radius, intensity), 64 a row: a month has no upper bound of pebbles, so they fit in
   * no array of uniforms. Null when there is nothing in it.
   */
  thread: { width: number; height: number; floats: Float32Array } | null
  /** Which of `Band.names.texts` the engine cannot sew: they are left to be written in the columns' `letters`. */
  unsewn: readonly number[]
  /** The texture `tOutline`, `rgba32f`, one row: the edge of a patch, see `outlineTable`. */
  outline: Float32Array | null
}

export interface Look {
  /** Pixels in a point: the screen's scale, at most `DENSEST`. */
  density: number
  night: boolean
}

/** Past this no eye sees more, and the working textures grow with its square. */
const DENSEST = 3
/**
 * The most pixels drawn at once: the working textures of a column are this size,
 * at 16 bytes a pixel. Smaller ones save nothing more: each column has its own
 * passes, which take memory too, and draws again what it shares with the next.
 */
export const COLUMN_PIXELS = 500_000
/** Points a column shares with each neighbour: what the light looks at around a pixel. */
export const REACH = 4
/** The widest texture every browser and phone can be counted on to have. */
const WIDEST = 4096

const COTTON_PAD = 12
const PATCH_PAD = 10
/** Cloth is drawn this much finer than the picture, then reduced. */
const FINER = 2
/** How far around its drawing the cotton is still pulled down by the thread. */
const COTTON_REACH = 7
/** The ring and its sand are described in a square this wide. */
const SAND_SIDE = 361

const SHAPE_DROP: Partial<Record<Shape, number>> = { shield: -0.06, pentagon: 0.03 }
const GROUNDS: Record<Ground, number> = { rays: 0, plain: 1, chevrons: 2, waves: 3 }

/** A colour as the shaders take it, from 0 to 1. */
export const unit = (colour: RGB): number[] => colour.map((c) => c / 255)
/** Whole pixels that hold `points`. A hair is taken off first: 417.0000001 is 417. */
const pixels = (points: number, density: number) => Math.ceil(points * density - 1e-6)

/** A drawing on the cloth, in the picture's points. */
interface Sewn {
  thread: Thread
  x: number
  y: number
  halfWidth: number
  halfHeight: number
  /** Half the thread's width. */
  pen: number
  /** The stitch's code, see `STITCHES`. A patch keeps its own thread: 0. */
  stitch: number
}

function around(thread: Thread, x: number, y: number, pen: number, stitch: number): Sewn {
  const farthest = (axis: 0 | 1) => thread.ends.reduce((far, end, i) => (i % 2 === axis ? Math.max(far, Math.abs(end)) : far), 0)
  return { thread, x, y, halfWidth: farthest(0), halfHeight: farthest(1), pen, stitch }
}

function sewn(strokes: Drawing, room: number, x: number, y: number, pen: number, stitch = 0): Sewn[] {
  const thread = threadOf(strokes, room)
  return thread ? [around(thread, x, y, pen, stitch)] : []
}

function threadTexture(marks: readonly Sewn[]): Plan["thread"] {
  if (marks.length === 0) return null
  const width = Math.max(...marks.map(({ thread }) => thread.count))
  const height = marks.length * 2
  const floats = new Float32Array(width * height * 4)
  marks.forEach(({ thread }, i) => {
    floats.set(thread.ends, i * 2 * width * 4)
    floats.set(thread.along, (i * 2 + 1) * width * 4)
  })
  return { width, height, floats }
}

/** Cuts the picture in `count` columns of the same width, to a pixel. */
function cut(count: number, width: number, height: number, density: number): Column[] {
  const shared = Math.ceil(REACH * density)
  return Array.from({ length: count }, (_, i) => {
    const x = Math.floor((i * width) / count)
    const end = Math.floor(((i + 1) * width) / count)
    const from = Math.max(0, x - shared)
    const to = Math.min(width, end + shared)
    return { x, width: end - x, drawn: { x: from * FINER, width: (to - from) * FINER, height: height * FINER }, letters: null }
  })
}

/** A piece of cloth, before it is cut in columns. */
interface Cloth {
  material: "cotton" | "patch"
  /** In points, the room around it included. */
  width: number
  height: number
  pad: number
  marks: readonly Sewn[]
  /** Where the names lie, in the picture's points. */
  names: { top: number; height: number } | null
  unsewn: readonly number[]
  reach: number
  uniforms: Uniforms
  outline: Float32Array | null
}

/** The fewest columns that each fit in memory and hold no more drawings than their uniforms can. */
function columnsOf({ marks, reach }: Cloth, width: number, height: number, density: number, columnPixels: number): { column: Column; held: number[] }[] {
  const perPoint = density * FINER
  const heldBy = ({ drawn }: Column) =>
    marks.flatMap(({ x, halfWidth }, i) => {
      const touches = x + halfWidth + reach > drawn.x / perPoint && x - halfWidth - reach < (drawn.x + drawn.width) / perPoint
      return touches ? [i] : []
    })
  // The names' texture is wider than its column.
  const widest = Math.min(WIDEST - 2 * Math.ceil(LETTERING.margin * perPoint), columnPixels / (height * FINER))
  for (let count = 1; count <= width; count++) {
    const columns = cut(count, width, height, density)
    if (columns.some(({ drawn }) => drawn.width > widest)) continue
    const held = columns.map((column) => ({ column, held: heldBy(column) }))
    if (held.every((one) => one.held.length <= MAX_MARKS)) return held
  }
  throw new Error(`cloth: no column can hold a picture ${width} by ${height}, or more than ${MAX_MARKS} drawings and names lie in one place`)
}

/** The slice of the names under a column and a little around it, cut to whole pixels and to the picture. */
function lettersOf(names: Cloth["names"], { drawn }: Column, width: number, perPoint: number): Column["letters"] {
  if (!names) return null
  const around = Math.ceil(LETTERING.margin * perPoint)
  const x = Math.max(0, drawn.x - around)
  const y = Math.max(0, Math.floor(names.top * perPoint))
  const right = Math.min(width * FINER, drawn.x + drawn.width + around)
  const foot = Math.min(drawn.height, Math.ceil((names.top + names.height) * perPoint - 1e-6))
  return foot > y ? { x, y, width: right - x, height: foot - y } : null
}

function planCloth(cloth: Cloth, { density, night }: Look, columnPixels: number): Plan {
  const { material, pad, marks, reach, outline } = cloth
  const width = pixels(cloth.width, density)
  const height = pixels(cloth.height, density)
  const perPoint = density * FINER
  const columns = columnsOf(cloth, width, height, density, columnPixels).map(({ column, held }) => ({
    column: { ...column, letters: lettersOf(cloth.names, column, width, perPoint) },
    held,
  }))
  const uniforms = columns.map(({ column: { drawn, letters }, held }): Uniforms => {
    const half = [drawn.width / perPoint / 2, drawn.height / perPoint / 2]
    const left = drawn.x / perPoint
    return {
      ...cloth.uniforms,
      ...(material === "cotton" && { uNames: letters ? [letters.x, letters.y, letters.width, letters.height] : [0, 0, 0, 0] }),
      uNight: night ? 1 : 0,
      uExt: half,
      uCen: [left + half[0], half[1]],
      uOrigin: [drawn.x, 0],
      uDrawn: [drawn.width, drawn.height],
      uPerPoint: perPoint,
      uReach: reach,
      uMarkN: held.length,
      uMarks: held.flatMap((i) => [marks[i].x, marks[i].y, marks[i].halfWidth, marks[i].halfHeight]),
      uPens: held.flatMap((i) => [i * 2, marks[i].thread.count, marks[i].pen, marks[i].stitch]),
    }
  })
  return { material, width, height, pad, columns: columns.map(({ column }) => column), uniforms, thread: threadTexture(marks), unsewn: cloth.unsewn, outline }
}

/** What a band and a tongue have in common. `centre` is the height of the drawings, from the cloth's top. */
function cotton(
  size: { width: number; height: number; centre: number },
  own: { ends: boolean; tongue: readonly [halfWidth: number, cut: number]; names: Cloth["names"]; unsewn: readonly number[]; marks: readonly Sewn[] },
  night: boolean,
): Cloth {
  const { cloth, thread, names: ink, hem } = night ? CLOTH.night : CLOTH.day
  const { width, height, centre } = size
  const pad = COTTON_PAD
  return {
    material: "cotton",
    width: width + 2 * pad,
    height: height + 2 * pad,
    pad,
    marks: own.marks,
    names: own.names && { top: pad + own.names.top, height: own.names.height },
    unsewn: own.unsewn,
    reach: COTTON_REACH,
    outline: null,
    uniforms: {
      uCloth: [pad, pad, pad + width, pad + height],
      uCentre: [pad + width / 2, pad + centre],
      uTongue: own.tongue,
      uEnds: own.ends ? 1 : 0,
      uDark: unit(cloth.dark),
      uLight: unit(cloth.light),
      uYarn: unit(thread),
      uInk: ink,
      uHem: unit(hem),
    },
  }
}

function bandCloth(band: Band, night: boolean): Cloth {
  const { ends, names, centre } = band
  const drawings = band.marks.flatMap(({ x, side, stitch, strokes }) => {
    const { code, width } = STITCHES[stitch]
    return sewn(strokes, side, COTTON_PAD + x, COTTON_PAD + centre, threadRadius(side) * width, code)
  })
  const texts = names?.texts ?? []
  const unsewn: number[] = []
  const sewnNames = texts.flatMap(({ text, x, size = NAME.size }, i) => {
    const name = threadOfName(text, size)
    if (!name) unsewn.push(i)
    if (!name || name === "bare") return []
    // Where the app writes the other names, a strip grown with the text moves the line down.
    const line = COTTON_PAD + (names ? names.top + (names.height * LETTERING.baseline) / LETTERING.strip : 0)
    return [around(name.thread, COTTON_PAD + x + name.x, line + name.y, (NAME.pen * size) / NAME.size, STITCHES.name.code)]
  })
  // With every name sewn, no strip is read.
  const strip = names?.texts && unsewn.length === 0 ? null : names
  return cotton(band, { ends, names: strip, unsewn, marks: [...drawings, ...sewnNames], tongue: [0, 0] }, night)
}

function tongueCloth({ end }: Tongue, night: boolean): Cloth {
  const { width, height, cut: depth, patchCentre } = TONGUES[end]
  return cotton({ width, height, centre: patchCentre }, { ends: false, names: null, unsewn: [], marks: [], tongue: [width / 2, depth] }, night)
}

/** Half the width of the thread a patch's drawing is sewn with. */
export const patchPen = (radius: number) => Math.max(1.15, radius * 0.05)

function patchCloth({ radius, shape, threads, ground, stitching, scallop, strokes }: Patch): Cloth {
  const colours = scallop ?? []
  if (colours.length > MAX_SCALLOP) throw new Error(`cloth: a scallop of ${colours.length} colours, room for ${MAX_SCALLOP}`)
  const centre = radius + PATCH_PAD
  const pen = patchPen(radius)
  const room = radius * (stitching >= 3 ? 1 : 1.08)
  const outline = outlineTable(shape, radius, colours.length > 0)
  const way = (step: number) => outline[step * 4 + 2]
  const round = way(OUTLINE_STEPS)
  // A whole number of threads goes round, so the border closes on itself.
  const turns = (step: number) => Math.round(round / step) / round
  const { cloth, border, drawing } = THREAD_SETS[threads]
  return {
    material: "patch",
    width: 2 * centre,
    height: 2 * centre,
    pad: PATCH_PAD,
    marks: sewn(strokes, room, centre, centre + radius * (SHAPE_DROP[shape] ?? 0), pen),
    names: null,
    unsewn: [],
    // Where the ground's pattern is whole again.
    reach: 1.3 * pen + 0.16 * radius,
    outline,
    uniforms: {
      uCentre: [centre, centre],
      uRadius: radius,
      uStitching: stitching,
      uGround: GROUNDS[ground],
      uBase: unit(cloth),
      uEdge: unit(border),
      uYarn: unit(drawing),
      uTurns: [turns(1.05), turns(0.35), turns(0.7), 1 / turns(radius * 0.115)],
      // The lobes are counted from the top.
      uRound: [round, lobesOf(round, radius), way((OUTLINE_STEPS * 3) / 4)],
      uScallopN: colours.length,
      uScallop: colours.flatMap(unit),
    },
  }
}

function planSand({ side, pebbles }: Sand, { density, night }: Look): Plan {
  const width = pixels(side, density)
  const stones = ringOf(pebbles)
  const rows = Math.ceil(stones.length / STONES_A_ROW)
  const floats = new Float32Array(STONES_A_ROW * rows * 4)
  stones.forEach((stone, i) => floats.set([stone.x, stone.y, stone.width / 2, pebbles[i].intensity], i * 4))
  const half = [SAND_SIDE / 2, SAND_SIDE / 2]
  return {
    material: "sand",
    width,
    height: width,
    pad: 0,
    columns: [{ x: 0, width, drawn: { x: 0, width, height: width }, letters: null }],
    uniforms: [
      { uExt: half, uCen: half, uNight: night ? 1 : 0, uPaper: unit((night ? CLOTH.night : CLOTH.day).paper), uStoneN: stones.length },
    ],
    thread: rows > 0 ? { width: STONES_A_ROW, height: rows, floats } : null,
    unsewn: [],
    outline: null,
  }
}

/** `columnPixels` is only ever given to check that columns leave no trace: see `pictures`. */
export function planOf(piece: Piece, look: Look, columnPixels = COLUMN_PIXELS): Plan {
  if (!(look.density > 0 && look.density <= DENSEST)) throw new Error(`cloth: a density must be above 0 and at most ${DENSEST}, not ${look.density}`)
  switch (piece.kind) {
    case "band":
      return planCloth(bandCloth(piece, look.night), look, columnPixels)
    case "tongue":
      return planCloth(tongueCloth(piece, look.night), look, columnPixels)
    case "patch":
      return planCloth(patchCloth(piece), look, columnPixels)
    case "sand":
      return planSand(piece, look)
  }
}
