/** Where the light leans, each in -1..1; up and right are positive. */
export type Lean = readonly [x: number, y: number]

export const REST: Lean = [0, 0]

/** How far from the stone's middle the light leans all the way, in CSS pixels. */
const REACH = 320

const clamp = (value: number) => Math.max(-1, Math.min(1, value))

/** The light leans toward the pointer: at rest over the stone's middle, fully at `REACH`. */
export function leanToward(box: Pick<DOMRect, "left" | "top" | "width" | "height">, x: number, y: number): Lean {
  return [clamp((x - box.left - box.width / 2) / REACH), clamp((box.top + box.height / 2 - y) / REACH)]
}
