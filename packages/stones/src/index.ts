/**
 * The live stones: drawn in code, one shared WebGL2 context, nothing running at
 * rest. Safe to import from a server-rendered client component; only
 * `StoneRenderer.create` and `loadStoneFields` need a browser.
 */
export { CONCEPTS } from "./concepts"
export { GLYPHS } from "./data/glyphs"
export { PALETTES } from "./data/palettes"
export { DEFAULT_FIELDS_URL, loadStoneFields } from "./fields"
export { revealIdFor, revealOf, revealView } from "./reveal"
export type { Course, Instant, RevealFilm, RevealId, StoneReveal } from "./reveal"
export { birthOf, clockOf, instantOf, TOOL, type BirthClock, type Stroke } from "./reveal-birth"
export { feelOf, type BirthFeel, type Hum, type Tap } from "./reveal-feel"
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
