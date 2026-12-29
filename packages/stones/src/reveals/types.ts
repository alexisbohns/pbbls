import type { ConceptShaders, Point, StoneConcept } from "../types"

/** One stretch of a birth: the progress it reaches, and the seconds it takes. */
export type Step = readonly [progress: number, seconds: number]

/**
 * A birth's own part of the clock. The time of the cut is missing on purpose: it
 * depends on the sign alone (`clockOf`), so the film waits for the tool.
 */
export interface Course {
  before: readonly Step[]
  /** The progress the film spends while the tool works. */
  cut: readonly [from: number, to: number]
  after: readonly Step[]
  /** The embers: progress follows the tool itself, since each point cools from the moment it is cut. */
  tied?: boolean
  /** The progress at which the stone cracks, for the hand to feel it. */
  shocks?: readonly number[]
}

/** How a birth plays. The background is nobody's business here: it never changes. */
export interface RevealFilm {
  course: Course
  /** A lean of the light the birth drives itself, at progress k. */
  tilt?: (k: number) => Point
}

/** The light shaders of the births. The dawns, the breaths and the silence share one. */
export type BirthShader = "cut" | "ember" | "short-ember" | "quartz-growing" | "break"

/** A reveal before it is applied to a stone. */
export interface RevealKind extends RevealFilm {
  id: string
  shader: BirthShader
  /** Its stone was hiding something: the bake differs from the stone's at rest. */
  ownBake?: true
  /** Replaces the reveal's chunks of the same name; the stone's own are kept otherwise. */
  shaders: Pick<ConceptShaders, "light"> & Partial<ConceptShaders>
}

/** A stone wrapped in a reveal. At progress 1 it draws the stone at rest. */
export interface StoneReveal extends StoneConcept {
  ceremony: true
  shader: BirthShader
  film: RevealFilm
}
