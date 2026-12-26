/**
 * The live stones: drawn in code, one shared WebGL2 context, nothing running at
 * rest. Safe to import from a server-rendered client component; only
 * `StoneRenderer.create`, `loadStoneFields` and `playReveal` need a browser.
 */
export { CONCEPTS } from "./concepts"
export { STARRY_OPAL_STAGES, starryOpalStages } from "./concepts/starry-opal-stages"
export { GLYPHS } from "./data/glyphs"
export { PALETTES } from "./data/palettes"
export { DEFAULT_FIELDS_URL, loadStoneFields } from "./fields"
export { playReveal, revealIdFor, revealOf, revealRoom, revealView } from "./reveal"
export type { PlayRevealOptions, RevealFilm, RevealId, Rgb, StoneReveal } from "./reveal"
export { StoneRenderer, type StoneCanvas, type StoneRendererOptions } from "./renderer"
export { signFrom, type GlyphStroke, type Sign } from "./sign"
export { detailClass, stoneFor, type DetailClass, type PebbleInputs, type PebbleStone } from "./stone-for"
export {
  BRIGHT_EMOTIONS,
  EMOTIONS,
  EXAMPLES,
  INTENSITIES,
  MATERIALS,
  MIXES,
  POLARITIES,
  RULE,
  materialFor,
  mixOf,
  seedOf,
  signOf,
  stoneOf,
  type Material,
  type Mix,
  type Moment,
  type MomentStone,
} from "./rule"
export type {
  Emotion,
  GlyphName,
  Intensity,
  MaterialId,
  Point,
  Polarity,
  StoneConcept,
  StoneCrop,
  StoneSpec,
  StoneView,
} from "./types"
