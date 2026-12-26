/**
 * The stone of a real pebble: from what the database holds to what the renderer
 * draws. The same seven inputs on every platform, and nothing else (N3).
 */
import { EMOTIONS, materialFor } from "./rule"
import { signFrom, type GlyphStroke } from "./sign"
import type { Emotion, Intensity, MaterialId, Polarity, StoneSpec, StoneView } from "./types"

export interface PebbleInputs {
  /** `pebbles.positiveness`: -1, 0 or 1. */
  positiveness: number
  /** `pebbles.intensity`: 1, 2 or 3. */
  intensity: number
  /** Category slugs of the one or two emotions, the main one first. */
  families: readonly string[]
  /** `glyphs.strokes` of the sign the server resolved, if any. */
  strokes?: readonly GlyphStroke[] | null
  pebbleId: string
  /** The size it is shown at: points (or CSS pixels) of the stone's longest side. */
  displayed: number
}

export interface PebbleStone {
  material: MaterialId
  spec: StoneSpec
  view: Required<Pick<StoneView, "px" | "displayed">>
}

/** The three sizes a stone is laid out at. */
export type DetailClass = 44 | 96 | 240

/**
 * The layout and the finest grain change with the size, so every platform picks
 * the size here, then scales the picture (N4). 44 is a simpler drawing: at 56
 * points a phone has the pixels for the full one, and shows the difference.
 */
export function detailClass(displayed: number): DetailClass {
  if (displayed <= 40) return 44
  if (displayed <= 140) return 96
  return 240
}

/** FNV-1a, 32 bits. A pebble id is hexadecimal and dashes: one byte per letter. */
export function fnv1a(text: string): number {
  let sum = 0x811c9dc5
  for (let i = 0; i < text.length; i++) sum = Math.imul(sum ^ (text.charCodeAt(i) & 255), 16777619)
  return sum >>> 0
}

const DRAWS = 99999

/**
 * The draw of a pebble's stone, 1 to 99999.
 *
 * The layouts take the seed as it is and multiply it by up to 977 before a
 * Park-Miller sequence: past two million that sequence would start out of its
 * range and lose bits. The shaders take `seed * 7.31 % 1000`, a 32-bit float:
 * every seed of this range gives its own value there, a hundredth apart, and the
 * next one would start over. So this is the widest range that repeats nothing.
 * Two pebbles share a draw once in 100,000, and look the same only if their
 * shape, size, emotions and sign are the same too. 0 is left out: some layouts
 * read it as no seed.
 */
export function seedOfPebble(pebbleId: string): number {
  return 1 + (fnv1a(pebbleId.toLowerCase()) % DRAWS)
}

const isEmotion = (family: string): family is Emotion => EMOTIONS.some((emotion) => emotion === family)

/**
 * The emotions of the stone. A family this build does not know is left out. With
 * none left the stone is grey: the one palette with no hue, so it claims no
 * feeling it was not told.
 */
export function emotionsOf(families: readonly string[]): Emotion[] {
  const known = families.filter(isEmotion)
  const two = known.filter((family, i) => known.indexOf(family) === i).slice(0, 2)
  return two.length ? two : ["shame"]
}

export const polarityOf = (positiveness: number): Polarity => (positiveness > 0 ? "highlight" : positiveness < 0 ? "lowlight" : "neutral")
export const sizeOf = (intensity: number): Intensity => (intensity >= 3 ? "large" : intensity >= 2 ? "medium" : "small")

export function stoneFor({ positiveness, intensity, families, strokes, pebbleId, displayed }: PebbleInputs): PebbleStone {
  const polarity = polarityOf(positiveness)
  const size = sizeOf(intensity)
  const emotions = emotionsOf(families)
  return {
    material: materialFor({ polarity, size, emotions }),
    spec: { polarity, size, emotions, glyph: signFrom(strokes), seed: seedOfPebble(pebbleId) },
    view: { px: detailClass(displayed), displayed },
  }
}
