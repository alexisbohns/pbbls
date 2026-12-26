import type { Size } from "@/lib/config/pebble-geometry"
import { SEED_CANVAS } from "@/lib/config/stone-geometry"

type Ellipse = { cx: number; cy: number; rx: number; ry: number; rotate: number; opacity: number }

export type GlintGeometry = {
  sheen: Ellipse
  /** The sweep band before it travels; it crosses `travel` units to the right. */
  sweep: { x: number; y: number; width: number; height: number; rotate: number; cx: number; cy: number }
  travel: number
  spark: string
}

const r2 = (n: number) => Math.round(n * 100) / 100

/** A four-point star, its arms bowed in to `0.16` of the radius. */
export function starPath(cx: number, cy: number, r: number): string {
  const k = r * 0.16
  const p = (x: number, y: number) => `${r2(x)} ${r2(y)}`
  return (
    `M${p(cx, cy - r)}Q${p(cx + k, cy - k)} ${p(cx + r, cy)}Q${p(cx + k, cy + k)} ${p(cx, cy + r)}` +
    `Q${p(cx - k, cy + k)} ${p(cx - r, cy)}Q${p(cx - k, cy - k)} ${p(cx, cy - r)}Z`
  )
}

/** The glint a press runs across the stone: fixed per size, in canvas units. */
export function glintGeometry(size: Size): GlintGeometry {
  const { width: W, height: H } = SEED_CANVAS[size]
  return {
    sheen: { cx: 0.38 * W, cy: 0.3 * H, rx: 0.3 * W, ry: 0.14 * H, rotate: -24, opacity: 0.9 },
    sweep: { x: -0.55 * W, y: -0.4 * H, width: 0.38 * W, height: 1.8 * H, rotate: 22, cx: W / 2, cy: H / 2 },
    travel: 1.6 * W,
    spark: starPath(0.33 * W, 0.25 * H, 0.085 * W),
  }
}
