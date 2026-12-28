import { describe, expect, it } from "vitest"
import { ARRIVALS, HOME_STONE, READ_WORDS } from "@/lib/blog/posts/what-a-day-is-made-of"
import { INTENSITIES, MIXES, POLARITIES } from "@/lib/blog/exhibitions/first-look/rule"
import { stillFile } from "./still-files"
import { WHAT_A_DAY_STILLS } from "./what-a-day-stills"
import { fits, madeStone, sentenceOf, stillOfKind } from "./what-a-day-text"

describe("what a day is made of, from a choice", () => {
  it("keeps the page's own draw for pride and joy, whatever the size", () => {
    for (const size of INTENSITIES) {
      expect(madeStone({ ...HOME_STONE, size }).seed).toBe(HOME_STONE.seed)
    }
    expect(madeStone({ ...HOME_STONE, emotions: ["joy"] }).seed).not.toBe(HOME_STONE.seed)
  })

  it("stands a shipped picture in for every kind of choice", () => {
    const files = new Set(WHAT_A_DAY_STILLS.map((still) => still.file))
    const mixes = { bright: ["joy"], mixed: ["joy", "fear"], heavy: ["fear"] } as const
    for (const polarity of POLARITIES) {
      for (const mix of MIXES) {
        for (const size of INTENSITIES) {
          const file = stillOfKind(madeStone({ polarity, size, emotions: mixes[mix], glyph: "wave" }))
          expect(files, file).toContain(file)
          expect(file).toContain(`.${size}.`)
        }
      }
    }
    expect(stillFile(HOME_STONE)).toBeTruthy()
  })

  it("reads a stone aloud", () => {
    expect(sentenceOf(HOME_STONE)).toBe(READ_WORDS.home)
    expect(sentenceOf(madeStone({ polarity: "lowlight", size: "small", emotions: ["fear", "shame"], glyph: "wave" }))).toBe(
      "Broken at the edges, so the moment was hard. Small, so it was a quiet one. Violet and grey, so there was fear and shame.",
    )
  })

  it("plays a birth on the reader's stone only where it suits", () => {
    const [dawn, , , gold, , silence] = ARRIVALS
    const quiet = madeStone({ polarity: "lowlight", size: "small", emotions: ["sadness"], glyph: "wave" })
    expect(fits(dawn, HOME_STONE)).toBe(true)
    expect(fits(gold, HOME_STONE)).toBe(false)
    expect(fits(silence, HOME_STONE)).toBe(false)
    expect(fits(silence, quiet)).toBe(true)
    for (const arrival of ARRIVALS) if (arrival.standIn) expect(fits(arrival, arrival.standIn.stone)).toBe(true)
  })
})
