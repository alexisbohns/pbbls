import { PALETTES } from "@pbbls/stones/data/palettes"
import { SHAPES } from "@pbbls/stones/data/shapes"
import { emotionsOf, polarityOf, sizeOf, type PebbleInputs } from "@pbbls/stones/stone-for"

export interface Silhouette {
  /** An SVG path in a box from -1 to 1, y down. */
  path: string
  colour: string
}

const paths = new Map<string, string>()

/** The stone's outline and the colour of its main emotion: what stands in while it is drawn. */
export function silhouetteOf({ positiveness, intensity, families }: Pick<PebbleInputs, "positiveness" | "intensity" | "families">): Silhouette {
  const size = sizeOf(intensity)
  const polarity = polarityOf(positiveness)
  const key = `${size}:${polarity}`
  let path = paths.get(key)
  if (path === undefined) {
    // One point in three: it is a flat shape, seen for an instant.
    const points = SHAPES[size][polarity].pts.filter((_, i) => i % 3 === 0)
    path = `M${points.map(([x, y]) => `${x.toFixed(3)} ${(-y).toFixed(3)}`).join("L")}Z`
    paths.set(key, path)
  }
  return { path, colour: PALETTES[emotionsOf(families)[0]][0] }
}
