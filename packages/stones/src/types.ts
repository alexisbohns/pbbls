/**
 * The vocabulary of the live stones (the blog's showcase). A stone is drawn from
 * a `StoneSpec` (what the moment was) by a `StoneConcept` (what it is made of),
 * under a `StoneView` (how it is looked at right now).
 */

import type { Sign } from "./sign"

export type Emotion = "joy" | "pride" | "peace" | "anger" | "fear" | "sadness" | "shame"

/** How the moment was. It gives the outline its shape. */
export type Polarity = "highlight" | "neutral" | "lowlight"

/** How strong it was. It gives the stone its size and relief. */
export type Intensity = "small" | "medium" | "large"

export type GlyphName =
  | "identity"
  | "wave"
  | "spiral"
  | "family"
  | "travel"
  | "arrow"
  | "weather"
  | "friends"
  | "spirituality"

export type MaterialId =
  | "starry-opal"
  | "onyx"
  | "malachite"
  | "veined-pebble"
  | "nicolo"
  | "night-opal"
  | "mended-basalt"
  | "labradorite"
  | "hot-crack"

export type Point = [number, number]
export type Vec4 = [number, number, number, number]

/** One moment, as a stone. The same spec always draws the same stone. */
export interface StoneSpec {
  size: Intensity
  polarity: Polarity
  /** One to three, the first is the one that weighs most. */
  emotions: readonly Emotion[]
  /** The engraved sign, by name or as a drawing, or none. */
  glyph: GlyphName | Sign | null
  seed: number
  /** Share of each emotion; defaults to 1, .5, .3. */
  weights?: readonly number[]
}

/**
 * A window on a stone, in stone units: the centre of the stone is (0, 0), its
 * longest side spans -1..1, y goes up. A window of width 2 / 3 is `px / 3` wide.
 */
export interface StoneCrop {
  /** Centre of the window. */
  x: number
  y: number
  width: number
  height: number
}

/** How a stone is looked at. Only `tilt` (and a reveal) changes between frames. */
export interface StoneView {
  /** CSS px of the stone's longest side, as it is laid out. */
  px: number
  /** The size it is shown at, when it is laid out at another (see `stoneFor`). Defaults to `px`. */
  displayed?: number
  night?: boolean
  /** The lean of the light, each in -1..1. */
  tilt?: Point
  /** Device pixel ratio; defaults to the screen's, capped at 2. */
  dpr?: number
  /** Extra samples per device pixel; defaults to 2 under 130 px, else 1.5. */
  supersample?: number
  /** Canvas side as a multiple of `px`, to hold the shadow (default 1.5). */
  extent?: number
  /**
   * Draw only this window of the stone, for a close view. `px` stays the size of
   * the whole stone; the canvas gets the window's size; `extent` is ignored.
   */
  crop?: StoneCrop
  /** Reveal progress 0..1 (1 is the stone at rest). */
  progress?: number
  /** Seconds since a reveal began (0 at rest). */
  time?: number
  /** Values for a concept's extra float uniforms. */
  params?: Readonly<Record<string, number>>
}

/** The signed-distance and dome fields of one outline, on a 256² grid. */
export interface ShapeField {
  /** Signed distance to the outline, positive inside. */
  distance: Float32Array
  /** Inflated membrane: 0 at the rim, 1 at the summit. */
  membrane: Float32Array
  /** Signed distance at a point in stone units (nearest cell). */
  at: (x: number, y: number) => number
  /** Optical centre. */
  centre: Point
  width: number
  height: number
  points: readonly Point[]
}

/** What a concept's JavaScript layout may read. */
export interface LayoutInput extends Omit<StoneSpec, "glyph"> {
  glyph: Sign | null
  px: number
}

export interface LayoutContext extends LayoutInput {
  field: ShapeField
}

/** Where the sign may sit: the largest scale that keeps `margin` from the rim. */
export interface GlyphPlacementOptions {
  margin?: number
  max?: number
  zone?: { c?: Point; r?: number }
}

/** The GLSL chunks a concept plugs into the three shader passes. */
export interface ConceptShaders {
  /** Helpers shared by the bake and the light pass. */
  common?: string
  /** `float edgeOf(vec2 p, float d)`: reshapes the outline. */
  edge?: string
  /** `void bake(vec2 p, float d, float dome, inout Bake b)`: the matter. */
  bake: string
  /** `vec3 light(Surf s)`. */
  light?: string
  /** `vec4 ground(vec2 p, float d)`: shadow and light on the paper. */
  ground?: string
  /** `vec4 above(vec2 p, float d)`: what floats over the stone. */
  above?: string
}

export interface StoneConcept {
  /** Unique: compiled programs and bakes are cached under it. */
  id: string
  shaders: ConceptShaders
  /** Share the bakes of the concept of this id: its bake shader must be the same. */
  bakeAs?: string
  /** Share the light program of the concepts that say the same: their light shader must be the same. */
  lightAs?: string
  /** Names of `uniforms` the bake does not read: changing them never bakes again. */
  lightUniforms?: readonly string[]
  /** Base placement of the sign. */
  glyph?: GlyphPlacementOptions
  /** Placement that depends on the moment; wins over `glyph`. */
  glyphFor?: (input: LayoutInput) => GlyphPlacementOptions
  /** Up to 32 vec4 of free per-concept data (`uData`). */
  data?: (context: LayoutContext) => Vec4[]
  /** Up to 48 planes of a cut gem (`uPlanes`). */
  planes?: (context: LayoutContext) => Vec4[]
  /** Extra float uniforms and their defaults; `StoneView.params` overrides them. */
  uniforms?: Readonly<Record<string, number>>
  /** True for a concept wrapped in a reveal: it also reads the stone before the tool. */
  ceremony?: boolean
  /**
   * For a reveal whose own last frame is not quite the resting stone: from
   * progress `from` the frame dissolves into `into`, and at 1 it is `into`.
   */
  settle?: { into: StoneConcept; from: number }
}
