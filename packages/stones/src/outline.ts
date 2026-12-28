/**
 * The flat shape that stands in while a stone is drawn, for the phone. The web's
 * `silhouette.ts` says the same in its own words, and its test holds them equal.
 */
import { PALETTES } from "./data/palettes"
import { SHAPES } from "./data/shapes"
import { emotionsOf, polarityOf, sizeOf, type PebbleInputs } from "./stone-for"
import type { Point } from "./types"

export interface Outline {
  /** A closed line in a box from -1 to 1, y down. */
  points: Point[]
  /** The primary of the main emotion, `#rrggbb`. */
  colour: string
}

export function outlineOf({ positiveness, intensity, families }: Pick<PebbleInputs, "positiveness" | "intensity" | "families">): Outline {
  // One point in three: it is a flat shape, seen for an instant.
  const points = SHAPES[sizeOf(intensity)][polarityOf(positiveness)].pts.filter((_, i) => i % 3 === 0).map(([x, y]): Point => [x, -y])
  return { points, colour: PALETTES[emotionsOf(families)[0]][0] }
}
