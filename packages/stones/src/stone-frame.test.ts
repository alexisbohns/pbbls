import { describe, expect, it } from "vitest"
import { stoneFrame, supersampleOf } from "./stone-frame"
import { detailClass } from "./stone-for"

/** A large stone's box: taller than wide, so the bake is trimmed at the sides. */
const LARGE = [0.8375, 1] as const

const frameAt = (displayed: number, density = 3) => {
  const px = detailClass(displayed)
  return stoneFrame({ px, displayed, dpr: density, extent: 1.5, supersample: supersampleOf(px), half: LARGE })
}

describe("stoneFrame", () => {
  // What `StoneRenderer.draw` made before these sums left it.
  it.each([
    [34, 153, 306, 221, 235],
    [56, 252, 504, 362, 386],
    [96, 432, 864, 622, 662],
    [240, 1080, 1620, 1164, 1242],
  ])("at %i points and density 3", (displayed, picture, light, bakeWidth, bakeHeight) => {
    const frame = frameAt(displayed)
    const px = detailClass(displayed)
    expect([frame.width, frame.height]).toEqual([picture, picture])
    expect([frame.lightWidth, frame.lightHeight]).toEqual([light, light])
    expect([frame.window.width, frame.window.height]).toEqual([bakeWidth, bakeHeight])
    expect(frame.window.texel).toBe(2.3 / bakeHeight)
    expect(frame.density).toBe((3 * displayed) / px)
    expect(frame.aa).toBe((1 / (px * frame.density * supersampleOf(px))) * 1.25)
  })

  it("keeps the light canvas under 4096 pixels", () => {
    const frame = stoneFrame({ px: 240, displayed: 2400, dpr: 2, extent: 1.5, supersample: 1.5, half: LARGE })
    expect([frame.lightWidth, frame.lightHeight]).toEqual([4096, 4096])
    expect(frame.width).toBe(7200)
  })

  it("covers only the window of a close view", () => {
    const frame = stoneFrame({ px: 240, displayed: 1200, dpr: 2, extent: 1.5, supersample: 1.5, half: LARGE, crop: { x: 0, y: 0, width: 0.5, height: 0.25 } })
    expect([frame.width, frame.height]).toEqual([600, 300])
    expect(frame.window.x).toBeGreaterThan(-0.6)
  })
})
