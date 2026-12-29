import { describe, expect, it } from "vitest"
import golden from "../golden/ring.json"
import { ringOf } from "./ring"
import type { RingPebble } from "./types"

const CENTRE = 180.5
const months = golden.map((month) => ({ ...month, pebbles: month.pebbles as RingPebble[] }))

describe("ringOf", () => {
  it.each(months)("places $name as the approved picture does", ({ pebbles, places }) => {
    const ring = ringOf(pebbles)
    expect(ring).toHaveLength(places.length)
    ring.forEach((at, i) => {
      expect(at.x).toBeCloseTo(places[i].x, 1)
      expect(at.y).toBeCloseTo(places[i].y, 1)
      expect(at.width).toBeCloseTo(places[i].width, 1)
    })
  })

  // Past 62 pebbles a month may settle elsewhere than the original puts it, and still be right.
  it("keeps a hundred stones apart and inside the ring", () => {
    const ring = ringOf(
      Array.from({ length: 100 }, (_, n): RingPebble => ({ day: 1 + ((n * 7) % 31), intensity: ((n % 3) + 1) as 1 | 2 | 3 })),
    )
    expect(ring).toHaveLength(100)
    ring.forEach((a, i) => {
      const out = Math.hypot(a.x - CENTRE, a.y - CENTRE)
      expect(out - a.width / 2).toBeGreaterThanOrEqual(90 - 1e-9)
      expect(out + a.width / 2).toBeLessThanOrEqual(168 + 1e-9)
      for (const b of ring.slice(0, i)) {
        expect((a.width + b.width) / 2 - Math.hypot(a.x - b.x, a.y - b.y)).toBeLessThanOrEqual(0.5)
      }
    })
  })
})
