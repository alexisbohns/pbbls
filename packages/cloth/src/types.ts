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

export interface Band {
  kind: "band"
  width: number
  height: number
  centre: number
  /** The cloth folds out of sight at both ends (the cover); otherwise it runs past the picture. */
  ends: boolean
  marks: readonly Mark[]
  /** The strip the names are written in, from the band's top: nothing of them shows outside it. Null without names. */
  names: { top: number; height: number } | null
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
