import { describe, expect, it } from "vitest"
import { revealIdFor } from "./reveal"
import {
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
  type Moment,
} from "./rule"

describe("mixOf", () => {
  it("reads only bright, mixed and only heavy feelings", () => {
    expect(mixOf(["joy", "pride", "peace"])).toBe("bright")
    expect(mixOf(["joy", "fear"])).toBe("mixed")
    expect(mixOf(["anger", "shame"])).toBe("heavy")
  })
})

describe("materialFor", () => {
  it("fills the nine cells", () => {
    const cells = POLARITIES.map((polarity) =>
      MIXES.map((mix) => materialFor({ polarity, size: "medium", emotions: EXAMPLES[polarity][mix][1] })),
    )
    expect(cells).toEqual([
      ["starry-opal", "onyx", "malachite"],
      ["veined-pebble", "nicolo", "malachite"],
      ["night-opal", "mended-basalt", "labradorite"],
    ])
  })

  it("cracks hot only for a very strong hard moment with anger and no bright feeling", () => {
    const hard: Moment = { polarity: "lowlight", size: "large", emotions: ["sadness", "anger"] }
    expect(materialFor(hard)).toBe("hot-crack")
    expect(materialFor({ ...hard, size: "medium" })).toBe("labradorite")
    expect(materialFor({ ...hard, emotions: ["sadness", "shame"] })).toBe("labradorite")
    expect(materialFor({ ...hard, emotions: ["anger", "joy"] })).toBe("mended-basalt")
    expect(materialFor({ ...hard, polarity: "neutral" })).toBe("malachite")
  })

  it("names every material the rule can give", () => {
    for (const row of Object.values(RULE)) {
      for (const material of Object.values(row)) expect(MATERIALS[material].name).toBeTruthy()
    }
    expect(Object.keys(MATERIALS)).toHaveLength(9)
  })

  it("has three examples per cell, each in its own mix", () => {
    for (const polarity of POLARITIES) {
      for (const mix of MIXES) {
        expect(EXAMPLES[polarity][mix]).toHaveLength(3)
        for (const emotions of EXAMPLES[polarity][mix]) expect(mixOf(emotions)).toBe(mix)
      }
    }
  })
})

describe("seedOf and signOf", () => {
  // These values are the approved board's: changing them changes every stone.
  it("keeps the board's draws", () => {
    expect(seedOf(["joy"])).toBe(21)
    expect(seedOf(["pride", "joy"])).toBe(32)
    expect(seedOf(["anger", "sadness"])).toBe(79)
    expect(signOf(["joy"])).toBe("identity")
    expect(signOf(["pride", "joy"])).toBe("family")
    expect(signOf(["shame", "shame"])).toBe("family")
  })

  it("reads only the two first emotions, in order", () => {
    expect(seedOf(["fear", "joy", "pride"])).toBe(seedOf(["fear", "joy"]))
    expect(seedOf(["fear", "joy"])).not.toBe(seedOf(["joy", "fear"]))
    for (const emotion of EMOTIONS) expect(seedOf([emotion])).toBe(seedOf([emotion, emotion]))
  })
})

describe("stoneOf", () => {
  const moment: Moment = { polarity: "highlight", size: "large", emotions: ["pride", "joy"] }

  it("gives the same moment the same stone", () => {
    expect(stoneOf(moment)).toEqual(stoneOf({ ...moment, emotions: ["pride", "joy"] }))
    expect(stoneOf(moment).spec).toMatchObject({ glyph: "family", seed: 32 })
  })

  it("keeps a chosen sign, or none", () => {
    expect(stoneOf({ ...moment, glyph: "wave" }).spec.glyph).toBe("wave")
    expect(stoneOf({ ...moment, glyph: null }).spec.glyph).toBeNull()
  })
})

describe("revealIdFor", () => {
  it("picks a birth for every moment", () => {
    for (const polarity of POLARITIES) {
      for (const size of INTENSITIES) {
        for (const mix of MIXES) {
          expect(revealIdFor({ polarity, size, emotions: EXAMPLES[polarity][mix][0] })).toBeTruthy()
        }
      }
    }
  })

  it("plays the films on their own stones", () => {
    expect(revealIdFor({ polarity: "neutral", size: "large", emotions: ["peace"] })).toBe("quartz-growing")
    expect(revealIdFor({ polarity: "lowlight", size: "medium", emotions: ["shame", "pride"] })).toBe("gold-mending")
    expect(revealIdFor({ polarity: "lowlight", size: "small", emotions: ["shame"] })).toBe("silence")
  })
})
