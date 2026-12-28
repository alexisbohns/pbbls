/**
 * The settled rule. The shape says how the moment was, the matter says what was
 * felt (only bright feelings, a mix, only heavy ones), the size says how strong
 * it was. One exception: a very strong hard moment with anger is a hot crack.
 * Pure functions: the same moment always gives the same stone.
 */
import type { Emotion, GlyphName, Intensity, MaterialId, Polarity, StoneSpec } from "./types"

export const EMOTIONS: readonly Emotion[] = ["joy", "pride", "peace", "anger", "fear", "sadness", "shame"]
export const BRIGHT_EMOTIONS: readonly Emotion[] = ["joy", "pride", "peace"]
export const POLARITIES: readonly Polarity[] = ["highlight", "neutral", "lowlight"]
export const INTENSITIES: readonly Intensity[] = ["small", "medium", "large"]

/** Whether the feelings are only bright, a mix, or only heavy. */
export type Mix = "bright" | "mixed" | "heavy"
export const MIXES: readonly Mix[] = ["bright", "mixed", "heavy"]

export const RULE: Record<Polarity, Record<Mix, MaterialId>> = {
  highlight: { bright: "starry-opal", mixed: "onyx", heavy: "malachite" },
  neutral: { bright: "veined-pebble", mixed: "nicolo", heavy: "malachite" },
  lowlight: { bright: "night-opal", mixed: "mended-basalt", heavy: "labradorite" },
}

export interface Material {
  name: string
  /** One line: what the matter says. */
  reason: string
}

export const MATERIALS: Record<MaterialId, Material> = {
  "starry-opal": { name: "White opal", reason: "A pale milk, full of small fires that move with the light." },
  onyx: { name: "Seam opal", reason: "Plain sandstone, and a bright seam running through it." },
  malachite: { name: "Malachite", reason: "Rings that grew around what was tight." },
  "veined-pebble": { name: "Veined pebble", reason: "An everyday pebble, crossed by a vein." },
  nicolo: { name: "Nicolo", reason: "One layer under another: the cut shows what was beneath." },
  "night-opal": { name: "Night opal", reason: "Almost black, with some fire left inside." },
  "mended-basalt": { name: "Mended basalt", reason: "Broken, then repaired with metal." },
  labradorite: { name: "Labradorite", reason: "Dark, with a blue that wakes when the light finds it." },
  "hot-crack": { name: "Hot crack", reason: "What has not cooled down yet." },
}

export function mixOf(emotions: readonly Emotion[]): Mix {
  const bright = emotions.filter((emotion) => BRIGHT_EMOTIONS.includes(emotion)).length
  if (bright === emotions.length) return "bright"
  return bright ? "mixed" : "heavy"
}

export interface Moment {
  polarity: Polarity
  size: Intensity
  /** One to three, the first is the one that weighs most. */
  emotions: readonly Emotion[]
}

export function materialFor({ polarity, size, emotions }: Moment): MaterialId {
  const material = RULE[polarity][mixOf(emotions)]
  // The hot crack only answers anger: on grief or shame its lava reads as a burn.
  if (size === "large" && material === "labradorite" && emotions.includes("anger")) return "hot-crack"
  return material
}

const SIGNS: readonly GlyphName[] = ["identity", "wave", "family", "spiral", "travel", "friends", "arrow", "weather"]

/** The draw of a moment's stone, taken from its two first emotions. */
export function seedOf(emotions: readonly Emotion[]): number {
  const [first, second = first] = emotions
  return 21 + EMOTIONS.indexOf(first) * 11 + EMOTIONS.indexOf(second) * 5
}

/** The sign of a moment that was not given one, taken from the same two emotions. */
export function signOf(emotions: readonly Emotion[]): GlyphName {
  const [first, second = first] = emotions
  return SIGNS[(EMOTIONS.indexOf(first) * 2 + EMOTIONS.indexOf(second)) % SIGNS.length]
}

export interface MomentStone {
  material: MaterialId
  spec: StoneSpec
}

/** The stone of a moment. A sign left out is chosen by the moment; `null` engraves nothing. */
export function stoneOf(moment: Moment & { glyph?: GlyphName | null }): MomentStone {
  const { polarity, size, emotions, glyph } = moment
  return {
    material: materialFor(moment),
    spec: {
      size,
      polarity,
      emotions: [...emotions],
      glyph: glyph === undefined ? signOf(emotions) : glyph,
      seed: seedOf(emotions),
    },
  }
}

/** Three example moments per cell of the rule: small, medium, large. */
export const EXAMPLES: Record<Polarity, Record<Mix, ReadonlyArray<readonly Emotion[]>>> = {
  highlight: {
    bright: [["peace"], ["joy", "pride"], ["pride", "joy"]],
    mixed: [["peace", "fear"], ["joy", "sadness"], ["pride", "fear", "joy"]],
    heavy: [["fear"], ["anger", "shame"], ["sadness", "fear", "anger"]],
  },
  neutral: {
    bright: [["peace"], ["pride", "joy"], ["joy", "peace", "pride"]],
    mixed: [["peace", "sadness"], ["joy", "fear"], ["sadness", "pride", "joy"]],
    heavy: [["shame"], ["sadness", "fear"], ["anger", "sadness", "shame"]],
  },
  lowlight: {
    bright: [["peace"], ["pride", "joy"], ["joy", "peace"]],
    mixed: [["peace", "fear"], ["pride", "sadness"], ["sadness", "joy", "pride"]],
    heavy: [["shame"], ["fear", "sadness"], ["anger", "sadness"]],
  },
}
