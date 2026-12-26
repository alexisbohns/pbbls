import { describe, expect, it } from "vitest"
import reference from "../../supabase/reference/emotion-categories.json"
import emotions from "../../supabase/reference/emotions.json"
import { PALETTES } from "./data/palettes"
import { EMOTIONS } from "./rule"
import { detailClass, fnv1a, seedOfPebble, stoneFor, type PebbleInputs } from "./stone-for"

const pebble: PebbleInputs = {
  positiveness: 1,
  intensity: 2,
  families: ["joy"],
  strokes: [{ d: "M10,10 L90,90", width: 6 }],
  pebbleId: "0f8fad5b-d9cb-469f-a165-70867728950e",
  displayed: 44,
}

describe("the palettes", () => {
  it("are the database's", () => {
    const tones = Object.fromEntries(
      reference.map((c) => [c.slug, [c.primary_color, c.secondary_color, c.light_color, c.shaded_color, c.dark_color].map((hex) => hex.slice(0, 7))]),
    )
    expect(tones).toEqual(PALETTES)
  })

  it("cover the family of every emotion", () => {
    const families: readonly string[] = EMOTIONS
    for (const { slug, category_slug } of emotions) expect(families, slug).toContain(category_slug)
  })
})

describe("stoneFor", () => {
  it("takes the shape from positiveness and the size from intensity", () => {
    const shapes = [-1, 0, 1].map((positiveness) => stoneFor({ ...pebble, positiveness }).spec.polarity)
    expect(shapes).toEqual(["lowlight", "neutral", "highlight"])
    const sizes = [1, 2, 3].map((intensity) => stoneFor({ ...pebble, intensity }).spec.size)
    expect(sizes).toEqual(["small", "medium", "large"])
  })

  it("takes the material from the families, the main one first", () => {
    expect(stoneFor(pebble).material).toBe("starry-opal")
    const mixed = stoneFor({ ...pebble, families: ["sadness", "joy"] })
    expect(mixed.material).toBe("onyx")
    expect(mixed.spec.emotions).toEqual(["sadness", "joy"])
  })

  it("counts two emotions of one family as one", () => {
    expect(stoneFor({ ...pebble, families: ["joy", "joy"] })).toEqual(stoneFor(pebble))
  })

  it("leaves an unknown family out, and is grey with none left", () => {
    expect(stoneFor({ ...pebble, families: ["wonder", "joy"] })).toEqual(stoneFor(pebble))
    expect(stoneFor({ ...pebble, families: ["wonder"] }).spec.emotions).toEqual(["shame"])
    expect(stoneFor({ ...pebble, families: [] }).spec.emotions).toEqual(["shame"])
  })

  it("engraves the strokes, or nothing", () => {
    expect(stoneFor(pebble).spec.glyph).toMatchObject({ width: 160, height: 160 })
    expect(stoneFor({ ...pebble, strokes: null }).spec.glyph).toBeNull()
    expect(stoneFor({ ...pebble, strokes: [{ d: "?" }] }).spec.glyph).toBeNull()
  })
})

describe("the draw", () => {
  it("is FNV-1a, 32 bits", () => {
    // The published test values.
    expect(fnv1a("")).toBe(0x811c9dc5)
    expect(fnv1a("a")).toBe(0xe40c292c)
    expect(fnv1a("foobar")).toBe(0xbf9cf968)
  })

  it("does not depend on the case of the id", () => {
    expect(seedOfPebble(pebble.pebbleId.toUpperCase())).toBe(seedOfPebble(pebble.pebbleId))
  })

  it("stays where the layouts and the shaders are exact, and rarely repeats", () => {
    const seeds = Array.from({ length: 5000 }, (_, i) => seedOfPebble(`${fnv1a(String(i)).toString(16)}-0000-4000-8000-${i}`))
    for (const seed of seeds) {
      expect(seed).toBeGreaterThan(0)
      expect(seed * 977 + 13).toBeLessThan(2 ** 31 - 1)
    }
    // By chance alone, 5000 draws in 99999 repeat about 123 times.
    expect(5000 - new Set(seeds).size).toBeLessThan(180)
  })

  it("gives every seed its own grain", () => {
    const grains = new Set(Array.from({ length: 99999 }, (_, i) => Math.fround(((i + 1) * 7.31) % 1000)))
    expect(grains.size).toBe(99999)
  })
})

describe("the detail classes", () => {
  it("change after 60 and 140", () => {
    expect([12, 60, 60.5, 61, 140, 141, 400].map(detailClass)).toEqual([44, 44, 96, 96, 96, 240, 240])
    expect(stoneFor({ ...pebble, displayed: 52 }).view).toEqual({ px: 44, displayed: 52 })
  })
})
