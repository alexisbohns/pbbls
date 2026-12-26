import { expect, it } from "vitest"
import signs from "../golden/signs.json"
import { CONCEPTS } from "./concepts"
import { SIGN_FLOOR } from "./glyph-layout"
import { signFrom } from "./sign"
import { layoutOf, stoneUniforms } from "./stone-layout"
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

it.each(SETS)("the eighteen domains stay readable on %s", (material, polarity, emotions, sizes) => {
  for (const [i, [name, paths]] of Object.entries(signs).entries()) {
    const glyph = signFrom(paths.map((d) => ({ d, width: 6 })))
    for (const size of sizes) {
      const spec = { polarity, size, emotions, glyph, seed: 4801 * (i + 1) }
      const { uGs } = stoneUniforms(spec, layoutOf(CONCEPTS[material], spec, 44))
      // The shader's scale is a little larger than the layout's.
      expect(uGs / 1.18, `${name}, ${size}`).toBeGreaterThan(SIGN_FLOOR * 0.99)
    }
  }
})
