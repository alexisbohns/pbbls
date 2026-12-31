/** What can be asked of the engine. Lengths are points, never pixels. */
import type { GlyphStroke } from "@pbbls/stones/sign"

export type RGB = readonly [number, number, number] // 0..255
export type Drawing = readonly GlyphStroke[] | null
export type Shape = "round" | "pebble" | "pentagon" | "hexagon" | "shield"
export type Ground = "rays" | "plain" | "chevrons" | "waves"
export type ThreadSet = "garance" | "sapin" | "nuit" | "ocre" | "prune" | "ecru" | "ciel" | "rose" | "encre"

/** Back stitch, stem stitch, satin stitch. */
export type Stitch = "back" | "stem" | "satin"

export interface Mark {
  x: number
  side: number
  stitch: Stitch
  strokes: Drawing // null: bare cloth, a patch goes there
}

/** A name to sew: its text, its middle from the band's left, and the size of its letters, `NAME.size` when it does not say. */
export interface Name {
  text: string
  x: number
  size?: number
}

export interface Band {
  kind: "band"
  width: number
  height: number
  centre: number
  /** The cloth folds out of sight at both ends (the cover); otherwise it runs past the picture. */
  ends: boolean
  marks: readonly Mark[]
  /**
   * The names, on a line `LETTERING.baseline` under `top` when the strip is `LETTERING.strip` high, and as far down it in a higher one. One whose signs the engine knows is sewn along their lines.
   * The others are written by whoever has the font, in the strip `height` high: nothing of them shows outside it.
   * Without `texts`, all are. Null without names.
   */
  names: { top: number; height: number; texts?: readonly Name[] } | null
}

export interface Tongue {
  kind: "tongue"
  end: "round" | "split"
}

export interface Patch {
  kind: "patch"
  radius: number
  shape: Shape
  threads: ThreadSet
  ground: Ground
  stitching: 1 | 2 | 3 | 4
  scallop: readonly RGB[] | null
  strokes: Drawing
}

export interface Sand {
  kind: "sand"
  side: number
  pebbles: readonly RingPebble[]
}

export interface RingPebble {
  day: number
  intensity: 1 | 2 | 3
}

export type Piece = Band | Tongue | Patch | Sand
