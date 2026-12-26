import type { ConceptShaders, Point, StoneConcept } from "../types"

export type Rgb = [number, number, number]

/** How a reveal plays around the stone. */
export interface RevealFilm {
  /** Seconds. */
  duration: number
  /** Brightness of the room at progress k (1 is the plain paper). */
  room: (k: number) => number
  /** A lean of the light the reveal drives itself. */
  tilt?: (k: number) => Point
  /** Colour of the room at k, when the reveal tints it. */
  sky?: (k: number, paper: Rgb) => Rgb
}

/** A reveal before it is applied to a stone. */
export interface RevealKind extends RevealFilm {
  id: string
  /** Replaces the reveal's chunks of the same name; the stone's own are kept otherwise. */
  shaders: Pick<ConceptShaders, "light"> & Partial<ConceptShaders>
}

/** A stone wrapped in a reveal. At progress 1 it draws the stone at rest. */
export interface StoneReveal extends StoneConcept {
  ceremony: true
  film: RevealFilm
}
