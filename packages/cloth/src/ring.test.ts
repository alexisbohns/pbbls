import { describe, expect, it } from "vitest"
import golden from "../golden/ring.json"
import { ring as original } from "../scripts/write-ring-golden"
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

  // ringOf skips pairs that cannot be touching; the original compares them all. A
  // crowded month turns any pair missed into points of difference, so none is allowed.
  it("places every month as comparing all pairs does, to the last bit", () => {
    const apart: string[] = []
    for (let count = 2; count <= 62; count += 4) {
      for (const days of [1, 2, 4, 8, 31]) {
        const pebbles = Array.from({ length: count }, (_, n): RingPebble => ({
          day: 10 + (n % days),
          intensity: ((n % 3) + 1) as 1 | 2 | 3,
        }))
        const want = original({ pebbles: pebbles.map((p) => ({ d: p.day, i: p.intensity })) }, 131, 90, 168, 1.35, 0.87)
        const off = Math.max(...ringOf(pebbles).map((at, i) => Math.hypot(at.x - want[i].x, at.y - want[i].y)))
        if (off !== 0) apart.push(`${count} pebbles in ${days} days: ${off} apart`)
      }
    }
    expect(apart).toEqual([])
  }, 30_000)

  // The golden months stop at 62.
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
