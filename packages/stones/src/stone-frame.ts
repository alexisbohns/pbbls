/**
 * How many pixels a stone at rest, or in a close view, takes at each step. Plain
 * arithmetic, shared by the web's renderer and the phone's layout script, so that
 * both draw the same picture.
 */
import { bakeWindow, type BakeWindow } from "./bake-window"
import type { StoneCrop } from "./types"

/** Largest canvas side asked of a graphics context. */
const MAX_CANVAS = 4096

/** Canvas side as a multiple of the stone's longest side, to hold the shadow. */
export const DEFAULT_EXTENT = 1.5

/** Extra samples per device pixel. */
export const supersampleOf = (px: number): number => (px < 130 ? 2 : 1.5)

/** Half a sample, in stone units: the shaders' `uAA`. */
export const aaOf = (px: number, density: number, supersample: number): number => (1 / (px * density * (supersample || 1))) * 1.25

export interface StoneFrame {
  /** The picture's size, in device pixels. */
  width: number
  height: number
  /** What the light pass draws, before it is reduced to the picture. */
  lightWidth: number
  lightHeight: number
  window: BakeWindow
  aa: number
  /** Device pixels per unit of `px`. */
  density: number
}

export function stoneFrame({
  px,
  displayed,
  dpr,
  extent,
  supersample,
  half,
  crop,
  scale = 1,
}: {
  /** The size the stone is laid out at. */
  px: number
  /** The size it is shown at. */
  displayed: number
  /** Device pixels per point. */
  dpr: number
  extent: number
  supersample: number
  /** Half width and half height of the stone's box. */
  half: readonly [number, number]
  /** A close view: its window instead of the whole stone and its shadow. */
  crop?: StoneCrop
  /** Density of the bake. */
  scale?: number
}): StoneFrame {
  // Laid out at `px`, then scaled by its density: the picture does not depend on the size it is shown at.
  const density = (dpr * displayed) / px
  const area = crop ?? { width: extent * 2, height: extent * 2 }
  // One stone unit of a picture is px / 2.
  const width = Math.round(((area.width * px) / 2) * density)
  const height = Math.round(((area.height * px) / 2) * density)
  const unit = (px * density * supersample) / 2
  const fit = Math.min(1, MAX_CANVAS / (unit * Math.max(area.width, area.height)))
  return {
    width,
    height,
    lightWidth: Math.round(unit * area.width * fit),
    lightHeight: Math.round(unit * area.height * fit),
    window: bakeWindow({ px, dpr: density, supersample, scale, half, crop }),
    aa: aaOf(px, density, supersample),
    density,
  }
}
