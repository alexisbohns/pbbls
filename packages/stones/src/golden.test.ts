import { describe, expect, it } from "vitest"
import golden from "../golden/stones.json"
import { GOLDEN_INPUTS, differences, goldenSet } from "../scripts/golden-set"
import { CONCEPTS } from "./concepts"
import { SIGN_FLOOR } from "./glyph-layout"

describe("the golden set", () => {
  // A failure means that stones move, on every platform. If they were meant to: npm run golden.
  it("is what the layouts still give", () => {
    expect(differences(golden, JSON.parse(JSON.stringify(goldenSet()))).slice(0, 20)).toEqual([])
  }, 60_000) // 66 layouts: 2 to 5 s on a CI machine

  it("covers every material at every size of layout", () => {
    const seen = new Set(golden.stones.map(({ expect: { material, px } }) => `${material} ${px}`))
    for (const material of Object.keys(CONCEPTS)) for (const px of [44, 96, 240]) expect(seen).toContain(`${material} ${px}`)
    expect(new Set(GOLDEN_INPUTS.map(({ sign }) => sign)).size).toBe(29)
  })

  it("has no sign below the floor", () => {
    for (const { input, expect: found } of golden.stones) {
      if (input.sign) expect(found.uGs / 1.18, `${input.sign} on ${found.material}`).toBeGreaterThan(SIGN_FLOOR * 0.99)
    }
  })
})
