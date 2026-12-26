/**
 * Which part of a stone a bake covers, and how finely. A whole stone is baked
 * on the stone's own box only; a close view too fine for that bake gets a bake
 * of the window it shows, at its own density.
 */
import type { StoneCrop } from "./types"

/** A bake's rectangle: lower left corner, size in texels, one texel in stone units. */
export interface BakeWindow {
  x: number
  y: number
  width: number
  height: number
  texel: number
}

/** The square a whole stone may be baked on, stone units. */
const HALF = 1.15
/** Kept around the outline: the light pass looks a little past it. */
const MARGIN = 0.24
/** Kept around a crop, so shading near its edge sees what lies beyond. */
const CROP_MARGIN = 0.22
/** A crop's bake is snapped to this grid, so a small pan reuses it. */
const CROP_STEP = 0.125
/** Longest side of a whole stone's bake, texels. */
const MAX_WHOLE = 1280
/** Area of a crop's bake: what a whole stone's costs at most. */
const MAX_CROP_TEXELS = 1.5e6

export function bakeWindow({
  px,
  dpr,
  supersample,
  scale,
  half,
  crop,
}: {
  px: number
  dpr: number
  supersample: number
  scale: number
  /** Half width and half height of the stone's box. */
  half: readonly [number, number]
  crop?: StoneCrop
}): BakeWindow {
  const samples = px * dpr * Math.min(supersample, 2) * scale
  const side = Math.max(96, Math.min(MAX_WHOLE, Math.round(samples * HALF)))
  const whole = (HALF * 2) / side
  // What the view itself asks for: one texel per sample.
  const wanted = 2 / samples

  if (crop && wanted < whole * 0.8) {
    const low = (centre: number, size: number) =>
      Math.max(-HALF, Math.floor((centre - size / 2 - CROP_MARGIN) / CROP_STEP) * CROP_STEP)
    const high = (centre: number, size: number) =>
      Math.min(HALF, Math.ceil((centre + size / 2 + CROP_MARGIN) / CROP_STEP) * CROP_STEP)
    const x = low(crop.x, crop.width)
    const y = low(crop.y, crop.height)
    const spanX = Math.max(CROP_STEP, high(crop.x, crop.width) - x)
    const spanY = Math.max(CROP_STEP, high(crop.y, crop.height) - y)
    const texel = Math.max(wanted, Math.sqrt((spanX * spanY) / MAX_CROP_TEXELS), Math.max(spanX, spanY) / 2048)
    // A window so wide that it is no finer than the whole stone: share that bake.
    if (texel < whole * 0.8) return { x, y, width: Math.ceil(spanX / texel), height: Math.ceil(spanY / texel), texel }
  }

  // Whole texels of the full square, so trimming it moves no sample.
  const trim = (reach: number) => Math.max(0, Math.floor((HALF - Math.min(HALF, reach + MARGIN)) / whole))
  const left = trim(half[0])
  const bottom = trim(half[1])
  return {
    x: -HALF + left * whole,
    y: -HALF + bottom * whole,
    width: side - 2 * left,
    height: side - 2 * bottom,
    texel: whole,
  }
}
