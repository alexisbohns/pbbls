/**
 * The iPhone's layout script: bundled into `layout.js` and run in bare
 * JavaScriptCore, without a page. Its globals are the whole contract with Swift,
 * which copies the bytes to Metal and overwrites only the lean.
 *
 * Call `stonesOpen` once, then `stonesPlan` for a stone; `stonesPass` answers for
 * the last plan. The script keeps the buffer `stonesOpen` is given: its bytes must
 * live as long as the context.
 */
import { clockOf, filmOf, type BirthClock } from "../../src/reveal-birth"
import { feelOf, type BirthFeel } from "../../src/reveal-feel"
import { revealIdFor, type RevealId } from "../../src/reveals/which"
import { remember } from "../../src/cache"
import { CONCEPTS } from "../../src/concepts"
import { decodeFields, FIELD_SHAPES, shapeField } from "../../src/fields"
import { PROBE_REACH, PROBES } from "../../src/glsl/bake"
import { outlineOf, type Outline } from "../../src/outline"
import { SIGN_FIELD_REACH, SIGN_FIELD_SIDE, SIGNS_KEPT, signSegments, type Sign } from "../../src/sign"
import { DEFAULT_EXTENT, stoneFrame, supersampleOf } from "../../src/stone-frame"
import { emotionsOf, polarityOf, sizeOf, stoneFor, type PebbleInputs } from "../../src/stone-for"
import { layoutOf, signOfSpec, stoneUniforms } from "../../src/stone-layout"
import { BIRTHS, leanAt } from "../births-table"
import { offsetOf, pack } from "./pack"

type BakePass = "matter" | "right" | "left" | "up" | "down" | "geometry"
export type PassName = "sign" | BakePass | "light" | `blank-${BakePass}` | "film"

/** Canvas side of a birth, as a multiple of the stone's longest side: what the breath carries off needs room. */
export const BIRTH_EXTENT = 1.9

/** Images of the film kept for one second of it; the phone draws between two. */
export const FILM_RATE = 120

export interface Job {
  inputs: PebbleInputs
  /** Device pixels per point. */
  density: number
  night: boolean
  /** The stone being born, instead of the stone at rest. */
  birth?: boolean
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
  /** The side of the square texture the drawing's distance is measured into, by the `sign` pass. */
  signSide: number
  /** The size of the matter, probe and geometry textures. */
  bake: Size
  /** The size the light pass draws. */
  light: Size
  /** The side of the square picture it is reduced to. */
  picture: number
  /** The byte of the light pass's uniforms where the lean (two floats) lies. */
  leanOffset: number
  /** Null for a stone at rest. */
  birth: BirthPlan | null
}

export interface BirthPlan extends BirthShaders {
  id: RevealId
  clock: BirthClock
  /** What the hand feels of it. */
  feel: BirthFeel
  /** The bytes of the light pass's uniforms where the film's progress and the share of the sign cut lie. */
  progressOffset: number
  cutOffset: number
  /** Images a second in the `film` pass: four floats each, the progress, the cut and the lean. */
  filmRate: number
  /** True when the stone before the tool differs from the stone: it is baked too, from the `blank-` passes. */
  hides: boolean
}

export interface BirthShaders {
  /** The material's name, or the birth's own when its stone was hiding something: `<name>_bake`. */
  bake: string
  /** `<name>_light`. */
  light: string
  /** The progress from which the image dissolves into the stone at rest, which is baked apart; null when the birth ends on it. */
  settleFrom: number | null
}

let opened = false
let passes: Map<string, ArrayBuffer> | null = null
const signs = new Map<string, Sign>()

function needOpen(): void {
  if (!opened) throw new Error("stones: stonesOpen has not been called")
}

/** The nine fields, already inflated. The buffer is kept, not copied: its bytes must live as long as the context. */
export function stonesOpen(fields: ArrayBuffer): void {
  decodeFields(fields)
  opened = true
}

/** A size of 0 or none would give empty textures or numbers that are not numbers, far from the cause. */
function needSize(name: string, value: number): void {
  if (!(Number.isFinite(value) && value > 0)) throw new Error(`stones: ${name} must be a number above 0, not ${value}`)
}

export function stonesMaterial(inputs: string): string {
  return stoneFor(JSON.parse(inputs) as PebbleInputs).material
}

function birthIdOf({ positiveness, intensity, families }: PebbleInputs): RevealId {
  return revealIdFor({ polarity: polarityOf(positiveness), size: sizeOf(intensity), emotions: emotionsOf(families) })
}

function birthShaders(material: string, id: RevealId): BirthShaders {
  const { shader, ownBake, settleFrom } = BIRTHS[id]
  const own = `${material}-${shader}`
  return { bake: ownBake ? own : material, light: own, settleFrom }
}

/** What the birth of such a stone is drawn with, before any is laid out. */
export function stonesBirth(inputs: string): BirthShaders & { material: string } {
  const given = JSON.parse(inputs) as PebbleInputs
  const { material } = stoneFor(given)
  return { material, ...birthShaders(material, birthIdOf(given)) }
}

/** The whole film, one image after the other; the last is its end. */
function filmPass(id: RevealId, clock: BirthClock): ArrayBuffer {
  const at = filmOf(BIRTHS[id].course, clock)
  const count = Math.ceil(clock.ends * FILM_RATE) + 1
  const film = new Float32Array(count * 4)
  for (let i = 0; i < count; i++) {
    const { progress, cut } = at(i / FILM_RATE)
    film.set([progress, cut, ...leanAt(BIRTHS[id], progress)], i * 4)
  }
  return film.buffer
}

/** Lays one stone out and packs the uniforms of all its passes, as the web's renderer sets them. */
export function stonesPlan(job: string): Plan {
  needOpen()
  // Before anything that can fail: the passes of the stone before must not be drawn for this one.
  passes = null
  const { inputs, density, night, birth } = JSON.parse(job) as Job
  needSize("density", density)
  needSize("inputs.displayed", inputs.displayed)
  const { material, spec, view } = stoneFor(inputs)
  const { px, displayed } = view
  const concept = CONCEPTS[material]
  const extent = birth ? BIRTH_EXTENT : DEFAULT_EXTENT
  const field = shapeField(spec.size, spec.polarity)
  const sizes = stoneFrame({ px, displayed, dpr: density, extent, supersample: supersampleOf(px), half: [field.width, field.height] })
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
    // The drawing's distance is measured on a square of its own, whatever the stone.
    ["sign", pack({ uExt: [SIGN_FIELD_REACH, SIGN_FIELD_REACH], uCen: [0, 0] })],
    ["matter", covering(0, 0, 0)],
    ...PROBES.map((at) => [at.name.slice(1).toLowerCase(), covering(at.x * texel * PROBE_REACH, at.y * texel * PROBE_REACH, 1)] as const),
    ["geometry", covering(0, 0, 0)],
  ])
  const light = { ...stone, uExt: [extent, extent], uCen: [0, 0] }
  const sign = signOfSpec(spec)
  let born: BirthPlan | null = null
  if (birth) {
    const id = birthIdOf(inputs)
    const clock = clockOf(BIRTHS[id].course, sign)
    born = {
      id,
      clock,
      feel: feelOf(id, BIRTHS[id].course, clock, spec.size),
      ...birthShaders(material, id),
      progressOffset: offsetOf("uK"),
      cutOffset: offsetOf("uCut"),
      filmRate: FILM_RATE,
      hides: sign !== null || BIRTHS[id].ownBake,
    }
    // The stone before the tool: the same passes, blanked.
    const blanked = (bytes: ArrayBuffer) => {
      const copy = bytes.slice(0)
      new DataView(copy).setFloat32(offsetOf("uBlank"), 1, true)
      return copy
    }
    if (born.hides) for (const [name, bytes] of [...made]) if (name !== "sign") made.set(`blank-${name}`, blanked(bytes))
    made.set("film", filmPass(id, clock))
    made.set("light", pack({ ...light, uCut: 1, uSoft: clock.soft }))
  } else made.set("light", pack(light))

  if (sign) remember(signs, sign.key, SIGNS_KEPT, () => sign)
  passes = made
  return {
    material,
    outline: `${spec.size}:${spec.polarity}`,
    sign: sign?.key ?? null,
    signSide: SIGN_FIELD_SIDE,
    bake: { width, height },
    light: { width: lightWidth, height: lightHeight },
    picture: sizes.width,
    leanOffset: offsetOf("uTilt"),
    birth: born,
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

/** Eight floats a segment, as `GlyphSegment` in the shaders: its ends, how far along each is, how wide the tool cuts there. */
export function stonesSign(key: string): ArrayBuffer {
  const sign = signs.get(key)
  if (!sign) throw new Error(`stones: no sign ${key} among the last plans`)
  const { segments, pens } = signSegments(sign)
  const count = segments.length / 4
  const floats = new Float32Array(count * 8)
  for (let i = 0; i < count; i++) floats.set([...segments.slice(i * 4, i * 4 + 4), ...pens.slice(i * 4, i * 4 + 4)], i * 8)
  return floats.buffer
}

/** The flat shape that stands in while a stone is drawn. */
export function stonesOutline(inputs: string): Outline {
  return outlineOf(JSON.parse(inputs) as PebbleInputs)
}

Object.assign(globalThis, { stonesOpen, stonesMaterial, stonesBirth, stonesPlan, stonesPass, stonesField, stonesSign, stonesOutline })
