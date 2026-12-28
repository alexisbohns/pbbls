/**
 * One name for one picture. The page and the manifest both ask here, so a still
 * picture cannot drift from the stone it stands in for.
 */
import { materialFor, seedOf } from "@/lib/blog/exhibitions/first-look/rule"
import type { MaterialId, StoneCrop, StoneSpec } from "@/lib/blog/exhibitions/first-look/types"
import type { ExhibitStone, RefusedConcept } from "./types"

export function specOf(stone: ExhibitStone): { material: MaterialId; spec: StoneSpec } {
  const { polarity, size, emotions, glyph, seed } = stone
  return {
    material: materialFor(stone),
    spec: { polarity, size, emotions: [...emotions], glyph, seed: seed ?? seedOf(emotions) },
  }
}

/** The starry opal's eighth and last layer. */
export const FINISHED_STAGE = 7

const code = (crop: StoneCrop) => [crop.x, crop.y, crop.width, crop.height].map((n) => Math.round(n * 100)).join("_")

export function stillFile(stone: ExhibitStone, extra: { stage?: number; crop?: StoneCrop } = {}): string {
  const { material, spec } = specOf(stone)
  const parts = [material, spec.polarity, spec.size, spec.emotions.join("-"), stone.glyph, String(spec.seed)]
  // The last layer is the finished stone, pixel for pixel: it shares the stone's picture.
  if (extra.stage !== undefined && extra.stage !== FINISHED_STAGE) parts.push(`layer${extra.stage}`)
  if (extra.crop) parts.push(`crop${code(extra.crop)}`)
  return `${parts.join(".")}.webp`
}

export function refusedFile(concept: RefusedConcept): string {
  return `refused.${concept}.webp`
}
