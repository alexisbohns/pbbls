import { describe, expect, it } from "vitest"
import { outlineTable } from "./outline"
import type { Shape } from "./types"

const SHAPES: Shape[] = ["round", "pebble", "pentagon", "hexagon", "shield"]
/** The directions of the table, y down: 0 is to the right. */
const RIGHT = 0, BOTTOM = 360, LEFT = 720, TOP = 1080, END = 1440

function read(table: Float32Array) {
  const column = (n: number) => Array.from({ length: table.length / 4 }, (_, i) => table[i * 4 + n])
  return { radius: column(0), slope: column(1), arc: column(2), core: column(3) }
}

describe("outlineTable", () => {
  it.each(SHAPES)("closes the edge of the %s patch on itself", (shape) => {
    for (const scallop of [false, true]) {
      const table = outlineTable(shape, 60, scallop)
      expect(table).toHaveLength(1441 * 4)
      const { radius, slope, core } = read(table)
      expect(radius[END]).toBeCloseTo(radius[0], 4)
      expect(slope[END]).toBeCloseTo(slope[0], 4)
      expect(core[END]).toBeCloseTo(core[0], 4)
    }
  })

  it("measures the way round in points", () => {
    const { radius, slope, arc } = read(outlineTable("round", 60, false))
    for (const i of [RIGHT, BOTTOM, TOP]) {
      expect(radius[i]).toBeCloseTo(0.97, 6)
      expect(slope[i]).toBe(1)
    }
    expect(arc[0]).toBe(0)
    expect(arc[END]).toBeCloseTo(2 * Math.PI * 0.97 * 60, 2)
  })

  // Distances from the centre to the right, the bottom, the left and the top, as `outline` of assets/cloth.ts gives them.
  it.each<[Shape, number[]]>([
    ["pebble", [0.98, 0.9114, 0.98, 0.9114]],
    ["pentagon", [0.9434, 0.8976, 0.9434, 1.0417]],
    ["hexagon", [0.9732, 0.8975, 0.9732, 0.8975]],
    ["shield", [0.8768, 1.0112, 0.8768, 0.8568]],
  ])("cuts the %s to its shape", (shape, expected) => {
    const { radius } = read(outlineTable(shape, 60, false))
    ;[RIGHT, BOTTOM, LEFT, TOP].forEach((at, i) => expect(radius[at]).toBeCloseTo(expected[i], 3))
  })

  it("leans where the edge does not face the centre", () => {
    const { slope } = read(outlineTable("hexagon", 60, false))
    expect(slope[BOTTOM]).toBeCloseTo(1, 4)
    expect(slope[BOTTOM + 80]).toBeCloseTo(0.9704, 4)
  })

  it("adds the scallop to the radius and never to the core", () => {
    const plain = read(outlineTable("round", 60, false))
    const scalloped = read(outlineTable("round", 60, true))
    expect(plain.radius).toEqual(plain.core)
    expect(scalloped.core).toEqual(plain.core)
    expect(scalloped.arc).toEqual(plain.arc)
    expect(scalloped.slope).toEqual(plain.slope)
    // A lobe stands at the top, and an even number of them goes round.
    expect(scalloped.radius[TOP]).toBeCloseTo(0.97 * 1.015, 5)
    const notches = scalloped.radius.filter((r, i, all) => i > 0 && i < END && r < all[i - 1] && r <= all[i + 1])
    expect(notches).toHaveLength(16)
  })
})
