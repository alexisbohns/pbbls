import { expect, it } from "vitest"
import drawings from "../golden/drawings.json"
import signs from "../golden/signs.json"
import { CONCEPTS } from "./concepts"
import { SIGN_FLOOR } from "./glyph-layout"
import { signFrom, type GlyphStroke } from "./sign"
import { layoutOf } from "./stone-layout"
import type { Emotion, Intensity, MaterialId, Polarity } from "./types"

const SIZES: readonly Intensity[] = ["small", "medium", "large"]
const SETS: ReadonlyArray<[MaterialId, Polarity, Emotion[], readonly Intensity[]]> = [
  ["starry-opal", "highlight", ["joy"], SIZES],
  ["onyx", "highlight", ["joy", "sadness"], SIZES],
  ["malachite", "highlight", ["sadness"], SIZES],
  ["veined-pebble", "neutral", ["peace"], SIZES],
  ["nicolo", "neutral", ["pride", "fear"], SIZES],
  ["night-opal", "lowlight", ["peace"], SIZES],
  ["mended-basalt", "lowlight", ["sadness", "joy"], SIZES],
  ["labradorite", "lowlight", ["fear"], SIZES],
  ["hot-crack", "lowlight", ["anger"], ["large"]],
]

const line = (d: string): GlyphStroke[] => [{ d, width: 6 }]
/** Shapes that fill their box to the corners take the most room. */
const DRAWINGS: Readonly<Record<string, readonly GlyphStroke[]>> = {
  ...Object.fromEntries(Object.entries(signs).map(([name, paths]) => [name, paths.map((d) => ({ d, width: 6 }))])),
  face: drawings.face,
  square: line("M0 0H100V100H0Z"),
  cross: line("M0 0L99 99M99 0L0 99"),
  peak: line("M0 0L50 90L100 0Z"),
}
const SEEDS = Array.from({ length: 3 }, (_, i) => 1 + ((i * 48271) % 99999))
/** Seeds that once left too little room. */
const TIGHT = [96416, 48272, 93086]

it.each(SETS)("a sign stays readable on %s", (material, polarity, emotions, sizes) => {
  const small: string[] = []
  for (const [name, strokes] of Object.entries(DRAWINGS)) {
    const glyph = signFrom(strokes)
    for (const size of sizes) {
      for (const seed of [...SEEDS, ...TIGHT]) {
        const spec = { polarity, size, emotions, glyph, seed }
        // The shader's scale is a little larger than the layout's.
        const scale = layoutOf(CONCEPTS[material], spec, 44).glyphScale / 1.18
        if (scale < SIGN_FLOOR * 0.99) small.push(`${name}, ${size}, ${seed}: ${scale.toFixed(3)}`)
      }
    }
  }
  expect(small).toEqual([])
}, 30000)
