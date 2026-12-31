/**
 * The iPhone's cloth script: bundled into `cloth.js` and run in bare
 * JavaScriptCore, without a page. Its globals are the whole contract with Swift,
 * which copies the bytes to Metal as they are and works nothing out itself.
 *
 * Call `clothPlan` for a picture; `clothUniforms`, `clothThread` and
 * `clothOutline` answer for the last plan. The others stand alone.
 *
 * To draw a plan: for each column, its `passes` in order, then `reduce`. One
 * command buffer may hold every column, and then each needs its own buffer of
 * uniforms and its own texture of names: what is written into a shared one
 * before the buffer runs is what every column reads. The other working textures
 * are shared, since a column is done with them before the next one starts.
 */
import { packer } from "@pbbls/stones/tools/pack"
import { CLOTH } from "../../src/colours"
import { OUTLINE_STEPS } from "../../src/limits"
import { planOf, unit, type Column, type Look, type Plan } from "../../src/plan"
import { ringOf } from "../../src/ring"
import { rowOf } from "../../src/row"
import { widthOfName } from "../../src/thread"
import { TONGUES } from "../../src/tongue"
import type { Piece, RingPebble } from "../../src/types"
import { cottonColours, edgeOf, patchColours, sewnIn, type FlatColours, type Sewn } from "./flat"
import { TEXTURES, UNIFORMS } from "./uniform-table"

export interface Job extends Look {
  piece: Piece
}

export type Format = "rgba8Unorm" | "rg32Float" | "rgba32Float" | "r8Unorm"
type Texture = "tThread" | "tOutline" | "tNames" | "tRelief" | "tDye"

export interface Pass {
  /** The fragment function, drawn with `cloth_vertex`. The column's uniforms are at buffer 0 of both. */
  name: string
  /** Its colour targets. The two of a weave are then read as `tRelief` and `tDye`. */
  targets: readonly Format[]
  /** The textures to bind. One the piece has not got is bound as a single empty pixel. */
  reads: ReadonlyArray<{ texture: Texture; index: number }>
}

export interface TextureSize {
  width: number
  height: number
  format: Format
}

export interface PhonePlan {
  material: Plan["material"]
  /** The picture, in pixels, `rgba8Unorm` and premultiplied, and the room around its cloth in points. */
  width: number
  height: number
  pad: number
  /** Pixels in a point where the passes draw: a column's `uPerPoint`, twice the density. The density itself for the sand. */
  perPoint: number
  columns: readonly Column[]
  /** The largest column drawn: the size of the textures every column can share. */
  working: { width: number; height: number }
  /** In order, for each column, over its `drawn` size. */
  passes: readonly Pass[]
  /**
   * The function that lays a column in the picture, at `x`, `width` wide: the last pass then draws into a working
   * texture, which this reads at its index 0, with a `float2` (x, 0) at buffer 0: `drawn.x`, less twice the pixel of the
   * picture where the target begins. `cloth_vertex` still reads a column's uniforms at the vertex's buffer 0. The target
   * is the picture or a strip of it that holds the column, loaded and not cleared, and cut to the column by a scissor.
   * Null: the last pass draws the picture itself.
   */
  reduce: "cloth_reduce" | null
  thread: TextureSize | null
  outline: TextureSize | null
  /** The places, among the band's `names.texts`, of the names left for the app to write: the engine lacks one of their signs. */
  unsewn: readonly number[]
  /**
   * What `tNames` holds, as large as the column's `letters`: how much of each pixel the names cover, row 0 at the top.
   * The names' strip (`Band.names`) must leave a point clear around every letter and its stroke, or they are cut.
   */
  namesFormat: Format
}

export interface Flat extends FlatColours {
  /** Where each drawing is sewn. */
  drawings: Sewn[]
  /** A patch's edge around its centre, in points, y down. Null for the others. */
  outline: Array<[number, number]> | null
}

const pass = (name: string, targets: readonly Format[], ...textures: Texture[]): Pass => ({
  name,
  targets,
  reads: textures.map((texture) => ({ texture, index: TEXTURES.indexOf(texture) })),
})
const WOVEN: readonly Format[] = ["rg32Float", "rgba8Unorm"]
const PICTURE: readonly Format[] = ["rgba8Unorm"]

/** Written out, since the shaders are not in this script; `entry.test.ts` holds them to the Metal ones. */
const PASSES: Record<Plan["material"], readonly Pass[]> = {
  cotton: [pass("cotton_weave", WOVEN, "tThread", "tNames"), pass("cotton_light", PICTURE, "tRelief", "tDye")],
  patch: [pass("patch_weave", WOVEN, "tThread", "tOutline"), pass("patch_light", PICTURE, "tOutline", "tRelief", "tDye")],
  sand: [pass("cloth_sand", PICTURE, "tThread")],
}

const uniforms = packer(UNIFORMS)
let last: Plan | null = null

function planned(): Plan {
  if (!last) throw new Error("cloth: no plan yet, call clothPlan first")
  return last
}

export function clothPlan(job: string): PhonePlan {
  // Before anything that can fail: the passes of the picture before must not be drawn for this one.
  last = null
  const { piece, density, night } = JSON.parse(job) as Job
  const plan = planOf(piece, { density, night })
  const { material, width, height, pad, columns, thread, unsewn, outline } = plan
  last = plan
  return {
    material,
    width,
    height,
    pad,
    perPoint: material === "sand" ? density : Number(plan.uniforms[0].uPerPoint),
    columns,
    working: {
      width: Math.max(...columns.map(({ drawn }) => drawn.width)),
      height: Math.max(...columns.map(({ drawn }) => drawn.height)),
    },
    passes: PASSES[material],
    reduce: material === "sand" ? null : "cloth_reduce",
    thread: thread && { width: thread.width, height: thread.height, format: "rgba32Float" },
    outline: outline && { width: OUTLINE_STEPS + 1, height: 1, format: "rgba32Float" },
    unsewn,
    namesFormat: "r8Unorm",
  }
}

/** The bytes of `ClothUniforms` for one column. */
export function clothUniforms(column: number): ArrayBuffer {
  const values = planned().uniforms[column]
  if (!values) throw new Error(`cloth: no column ${column}`)
  return uniforms.pack(values)
}

export function clothThread(): ArrayBuffer | null {
  const { thread } = planned()
  return thread && new Float32Array(thread.floats).buffer
}

export function clothOutline(): ArrayBuffer | null {
  const { outline } = planned()
  return outline && new Float32Array(outline).buffer
}

export function clothRing(pebbles: string): ReturnType<typeof ringOf> {
  return ringOf(JSON.parse(pebbles) as RingPebble[])
}

export function clothRow(row: string): ReturnType<typeof rowOf> {
  return rowOf(JSON.parse(row) as Parameters<typeof rowOf>[0])
}

/** The width of a name sewn in letters of `size` points, or null when the engine cannot sew it: what `ClothAlphabet.width` answers without this script. */
export function clothNameWidth(name: string, size: number): number | null {
  return widthOfName(name, size)
}

export function clothTongues(): typeof TONGUES {
  return TONGUES
}

/** The flat shape that stands in while a picture is drawn. */
export function clothFlat(piece: string, night: boolean): Flat {
  const asked = JSON.parse(piece) as Piece
  const drawings = sewnIn(asked)
  if (asked.kind === "patch") {
    const { radius, shape, threads, scallop } = asked
    const edge = edgeOf(shape, (scallop?.length ?? 0) > 0)
    const outline = edge.map((far, i): [number, number] => {
      const angle = (i / edge.length) * 2 * Math.PI
      return [far * radius * Math.cos(angle), far * radius * Math.sin(angle)]
    })
    return { ...patchColours(threads, night), drawings, outline }
  }
  if (asked.kind !== "sand") return { ...cottonColours(night), drawings, outline: null }
  // The sand is light and shade on the paper: flat, it is the paper.
  const paper = unit((night ? CLOTH.night : CLOTH.day).paper)
  return { cloth: paper, thread: paper, names: null, hem: paper, drawings, outline: null }
}

Object.assign(globalThis, { clothPlan, clothUniforms, clothThread, clothOutline, clothRing, clothRow, clothNameWidth, clothTongues, clothFlat })
