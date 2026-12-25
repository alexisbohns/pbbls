import { describe, expect, it } from "vitest"
import { hash } from "./math"

describe("hash", () => {
  it("gives the same numbers as the shaders' h11", () => {
    // Pinned: a change here changes the grain of every stone, on every platform.
    expect([0, 1, 1.5, 21, 90533, 755021, -3.25].map((value) => hash(value) * 16777216)).toMatchInlineSnapshot(`
      [
        9794607,
        13316767,
        7383279,
        7781485,
        4385824,
        7846759,
        930265,
      ]
    `)
  })

  it("reads its argument on steps of 1/64", () => {
    expect(hash(2 + 1 / 256)).toBe(hash(2))
    expect(hash(2 + 1 / 64)).not.toBe(hash(2))
  })
})
