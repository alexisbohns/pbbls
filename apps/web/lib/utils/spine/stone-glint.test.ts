import { describe, expect, it } from "vitest"
import { glintGeometry, starPath } from "./stone-glint"

describe("glintGeometry", () => {
  it("matches the mock's medium glint", () => {
    const glint = glintGeometry("medium")
    expect(glint.sheen).toMatchObject({ cx: 98.8, cy: 78, rx: 78, rotate: -24 })
    expect(glint.travel).toBe(416)
    expect(glint.sweep).toMatchObject({ x: -143, y: -104, height: 468 })
  })
})

describe("starPath", () => {
  it("draws the mock's four-point spark", () => {
    expect(starPath(82.5, 50, 21.25)).toBe(
      "M82.5 28.75Q85.9 46.6 103.75 50Q85.9 53.4 82.5 71.25Q79.1 53.4 61.25 50Q79.1 46.6 82.5 28.75Z",
    )
  })
})
