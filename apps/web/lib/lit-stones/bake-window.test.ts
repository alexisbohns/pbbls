import { describe, expect, it } from "vitest"
import { bakeWindow } from "./bake-window"

const stone = { dpr: 2, supersample: 1.5, scale: 1, half: [1, 0.8] as const }

describe("bakeWindow", () => {
  it("keeps the texel grid of the whole square when it trims it to the stone", () => {
    const window = bakeWindow({ ...stone, px: 250 })
    const texel = 2.3 / 862
    expect(window.texel).toBeCloseTo(texel, 12)
    expect((window.x + 1.15) / texel).toBeCloseTo(Math.round((window.x + 1.15) / texel), 8)
    expect((window.y + 1.15) / texel).toBeCloseTo(Math.round((window.y + 1.15) / texel), 8)
    expect(window.y).toBeLessThanOrEqual(-0.8 - 0.2)
    expect(window.height).toBeLessThan(window.width)
  })

  it("shares the whole stone's bake when a crop needs no more detail", () => {
    const crop = { x: 0, y: 0, width: 1, height: 1 }
    expect(bakeWindow({ ...stone, px: 250, crop })).toEqual(bakeWindow({ ...stone, px: 250 }))
  })

  it("bakes the window of a close view more finely, within its budget", () => {
    const whole = bakeWindow({ ...stone, px: 1260 })
    const close = bakeWindow({ ...stone, px: 1260, crop: { x: 0, y: 0, width: 0.62, height: 0.8 } })
    expect(close.texel).toBeLessThan(whole.texel * 0.7)
    expect(close.width * close.height).toBeLessThan(1.52e6)
  })

  it("reuses a crop's bake across a small pan", () => {
    const at = (x: number) => bakeWindow({ ...stone, px: 1260, crop: { x, y: 0.01, width: 0.6, height: 0.6 } })
    expect(at(0.03)).toEqual(at(0.04))
  })
})
