/**
 * The iPhone's layout script: bundled into `layout.js` and run in bare
 * JavaScriptCore, without a page. Its globals are the whole contract with Swift,
 * which copies the bytes to Metal and overwrites only the lean.
 *
 * Call `stonesOpen` once, then `stonesPlan` for a stone; `stonesPass` answers for
 * the last plan.
 */
import { remember } from "../../src/cache"
import { CONCEPTS } from "../../src/concepts"
import { PALETTES } from "../../src/data/palettes"
import { SHAPES } from "../../src/data/shapes"
import { decodeFields, FIELD_SHAPES, shapeField } from "../../src/fields"
import { PROBE_REACH, PROBES } from "../../src/glsl/bake"
import { signSegments, type Sign } from "../../src/sign"
import { DEFAULT_EXTENT, stoneFrame, supersampleOf } from "../../src/stone-frame"
import { emotionsOf, polarityOf, sizeOf, stoneFor, type PebbleInputs } from "../../src/stone-for"
import { layoutOf, signOfSpec, stoneUniforms } from "../../src/stone-layout"
import type { Point } from "../../src/types"
import { offsetOf, pack } from "./pack"

export type PassName = "matter" | "right" | "left" | "up" | "down" | "geometry" | "light"

export interface Job {
  inputs: PebbleInputs
  /** Device pixels per point. */
  density: number
  night: boolean
}

interface Size {
  width: number
  height: number
}

export interface Plan {
  material: string
  /** Names the field: ask `stonesField`. */
  outline: string
  /** The engraved drawing's key: ask `stonesSign`. */
  sign: string | null
  /** The size of the matter, probe and geometry textures. */
  bake: Size
  /** The size the light pass draws. */
  light: Size
  /** The side of the square picture it is reduced to. */
  picture: number
  /** The byte of the light pass's uniforms where the lean (two floats) lies. */
  leanOffset: number
}

/** As many drawings as the phone keeps as textures. */
const MAX_SIGNS = 12

let opened = false
let passes: Map<string, ArrayBuffer> | null = null
const signs = new Map<string, Sign>()

function needOpen(): void {
  if (!opened) throw new Error("stones: stonesOpen has not been called")
}

/** The nine fields, already inflated. */
export function stonesOpen(fields: ArrayBuffer): void {
  decodeFields(fields)
  opened = true
}

export function stonesMaterial(inputs: string): string {
  return stoneFor(JSON.parse(inputs) as PebbleInputs).material
}

/** Lays one stone out and packs the uniforms of all its passes, as the web's renderer sets them. */
export function stonesPlan(job: string): Plan {
  needOpen()
  // Before anything that can fail: the passes of the stone before must not be drawn for this one.
  passes = null
  const { inputs, density, night } = JSON.parse(job) as Job
  const { material, spec, view } = stoneFor(inputs)
  const { px, displayed } = view
  const concept = CONCEPTS[material]
  const field = shapeField(spec.size, spec.polarity)
  const sizes = stoneFrame({ px, displayed, dpr: density, extent: DEFAULT_EXTENT, supersample: supersampleOf(px), half: [field.width, field.height] })
  const { window, lightWidth, lightHeight } = sizes
  const { x, y, width, height, texel } = window

  const layout = layoutOf(concept, spec, px)
  const stone = {
    ...stoneUniforms(spec, layout),
    ...concept.uniforms,
    uPlanes: layout.planes.flat(),
    uPlaneN: layout.planes.length,
    uData: layout.data.flat(),
    uDataN: layout.data.length,
    uBake: [1 / (width * texel), 1 / (height * texel), -x / (width * texel), -y / (height * texel)],
    uPx: px,
    uAA: sizes.aa,
    uNight: night ? 1 : 0,
    // A stone at rest: nothing blanked, no film running.
    uBlank: 0,
    uT: 0,
    uK: 1,
  }

  // The bake draws its own window; a probe is the same, moved a little to one side.
  const half = [(width * texel) / 2, (height * texel) / 2]
  const covering = (dx: number, dy: number, probe: number) =>
    pack({ ...stone, uExt: half, uCen: [x + half[0] + dx, y + half[1] + dy], uTexel: texel, uProbe: probe })
  const made = new Map<string, ArrayBuffer>([
    ["matter", covering(0, 0, 0)],
    ...PROBES.map((at) => [at.name.slice(1).toLowerCase(), covering(at.x * texel * PROBE_REACH, at.y * texel * PROBE_REACH, 1)] as const),
    ["geometry", covering(0, 0, 0)],
    ["light", pack({ ...stone, uExt: [DEFAULT_EXTENT, DEFAULT_EXTENT], uCen: [0, 0] })],
  ])

  const sign = signOfSpec(spec)
  if (sign) remember(signs, sign.key, MAX_SIGNS, () => sign)
  passes = made
  return {
    material,
    outline: `${spec.size}:${spec.polarity}`,
    sign: sign?.key ?? null,
    bake: { width, height },
    light: { width: lightWidth, height: lightHeight },
    picture: sizes.width,
    leanOffset: offsetOf("uTilt"),
  }
}

export function stonesPass(name: PassName): ArrayBuffer {
  if (!passes) throw new Error("stones: no plan yet, call stonesPlan first")
  const bytes = passes.get(name)
  if (!bytes) throw new Error(`stones: no pass ${name}`)
  return bytes.slice(0)
}

/** Distance to the outline and dome, one pair of floats a cell, row 0 at the lowest y. */
export function stonesField(outline: string): ArrayBuffer {
  needOpen()
  const shape = FIELD_SHAPES.find(([size, polarity]) => `${size}:${polarity}` === outline)
  if (!shape) throw new Error(`stones: no outline ${outline}`)
  const { distance, membrane } = shapeField(...shape)
  const pairs = new Float32Array(distance.length * 2)
  for (let i = 0; i < distance.length; i++) pairs.set([distance[i], membrane[i]], i * 2)
  return pairs.buffer
}

/** Eight floats a segment, as `GlyphSegment` in the shaders: ends, how far along each is, two unused. */
export function stonesSign(key: string): ArrayBuffer {
  const sign = signs.get(key)
  if (!sign) throw new Error(`stones: no sign ${key} among the last plans`)
  const { segments, along } = signSegments(sign)
  const count = segments.length / 4
  const floats = new Float32Array(count * 8)
  for (let i = 0; i < count; i++) floats.set([...segments.slice(i * 4, i * 4 + 4), along[i * 2], along[i * 2 + 1]], i * 8)
  return floats.buffer
}

/** The flat shape that stands in while a stone is drawn, as the web's (`silhouette.ts`): a box from -1 to 1, y down. */
export function stonesOutline(inputs: string): { points: Point[]; colour: string } {
  const { positiveness, intensity, families } = JSON.parse(inputs) as PebbleInputs
  // One point in three: it is a flat shape, seen for an instant.
  const points = SHAPES[sizeOf(intensity)][polarityOf(positiveness)].pts.filter((_, i) => i % 3 === 0).map(([x, y]): Point => [x, -y])
  return { points, colour: PALETTES[emotionsOf(families)[0]][0] }
}

Object.assign(globalThis, { stonesOpen, stonesMaterial, stonesPlan, stonesPass, stonesField, stonesSign, stonesOutline })
