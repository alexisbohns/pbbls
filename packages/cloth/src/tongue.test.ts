import { describe, expect, it } from "vitest"
import { TONGUES } from "./tongue"

// The table of C7 in docs/superpowers/specs/2026-12-29-cloth-cover-band-patch-design.md.
describe("tongues", () => {
  it("holds the two ends", () => {
    expect(TONGUES).toEqual({
      round: { width: 172, height: 250, cut: 0, patchRadius: 60, patchCentre: 162, nameTop: 268 },
      split: { width: 164, height: 282, cut: 36, patchRadius: 60, patchCentre: 158, nameTop: 296 },
    })
  })
})
