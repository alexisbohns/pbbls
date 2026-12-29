/** The edge of a patch, direction by direction, ready for the shader to read. */
import { OUTLINE_STEPS as STEPS } from "./limits"
import type { Shape } from "./types"

/** The table has one entry every quarter of a degree. Angles grow clockwise from the right. */
const TOP = (STEPS * 3) / 4
/** A flat side: the direction it faces and its distance from the centre. */
type Side = readonly [facing: number, distance: number]

const regular = (count: number, first: number): Side[] =>
  Array.from({ length: count }, (_, i) => [first + (i * 2 * Math.PI) / count, 0.88])

const SIDES: Record<Exclude<Shape, "round" | "pebble">, readonly Side[]> = {
  pentagon: regular(5, Math.PI / 2),
  hexagon: regular(6, Math.PI / 6),
  shield: [
    [-Math.PI / 2, 0.84],
    [0, 0.86],
    [Math.PI, 0.86],
    [0.92, 0.84],
    [Math.PI - 0.92, 0.84],
  ],
}
/** The higher, the sharper the corners between flat sides. */
const CORNERS = 11

/** The distance from the centre to the edge towards `angle`, as a share of the patch's radius. */
function edge(shape: Shape, angle: number): number {
  if (shape === "round") return 0.97
  if (shape === "pebble") {
    const squircle = Math.abs(Math.cos(angle)) ** 2.3 + Math.abs(Math.sin(angle) / 0.93) ** 2.3
    return 0.98 * squircle ** (-1 / 2.3)
  }
  let pull = 0
  for (const [facing, distance] of SIDES[shape]) {
    const towards = Math.cos(angle - facing) / distance
    if (towards > 0) pull += towards ** CORNERS
  }
  return 1.02 * pull ** (-1 / CORNERS)
}

/** How squarely the edge faces the centre: what turns a distance along a ray into a distance to the edge. */
function slopeAt(shape: Shape, angle: number, distance: number): number {
  const change = (edge(shape, angle + 0.004) - edge(shape, angle - 0.004)) / 0.008
  return 1 / Math.hypot(1, Math.max(-1.2, Math.min(1.2, change / distance)))
}

/** Lobes along a scalloped edge `round` points long: an even number, so that one can stand at the top. */
export const lobesOf = (round: number, radius: number) => 2 * Math.round(round / (radius * 0.4) / 2)

/**
 * Four floats a step: the edge's distance from the centre as a share of
 * `radius`, its slope, the way round so far in points, and the distance without
 * the scallop. With `scallop`, the first of them carries the lobes.
 */
export function outlineTable(shape: Shape, radius: number, scallop: boolean): Float32Array {
  const angles = Array.from({ length: STEPS + 1 }, (_, i) => (i / STEPS) * 2 * Math.PI)
  const core = angles.map((angle) => edge(shape, angle))
  const arc = [0]
  for (let i = 1; i <= STEPS; i++) {
    arc.push(arc[i - 1] + Math.hypot(core[i] * ((2 * Math.PI) / STEPS), core[i] - core[i - 1]) * radius)
  }
  const lobes = lobesOf(arc[STEPS], radius)
  const lobe = (i: number) => ((arc[i] - arc[TOP]) / arc[STEPS]) * lobes + 0.5

  const table = new Float32Array((STEPS + 1) * 4)
  angles.forEach((angle, i) => {
    const rim = scallop ? core[i] * (0.93 + 0.085 * Math.sqrt(Math.abs(Math.sin(Math.PI * lobe(i))))) : core[i]
    table.set([rim, slopeAt(shape, angle, core[i]), arc[i], core[i]], i * 4)
  })
  return table
}
