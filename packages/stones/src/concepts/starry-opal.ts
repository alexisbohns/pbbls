/**
 * White opal, still in its rock: a milk full of tight grains of fire, some
 * scattered, some run into veins. Leaning the light passes it from one to the
 * other. The id is older than this look, which has no star.
 */
import { shapeField } from "../fields"
import type { StoneConcept } from "../types"
import { opalShaders } from "./shared/opal"

export const starryOpal: StoneConcept = {
  id: "starry-opal",
  glyphFor: ({ size, polarity }) => ({ margin: 0.21, max: 0.52, zone: { c: shapeField(size, polarity).centre } }),
  shaders: opalShaders(true),
}
