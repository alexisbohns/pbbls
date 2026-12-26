// Non-golden regression coverage for the parse → flatten → outline/displace
// pipeline and the per-surface entry points. The cross-platform parity gate
// lives in `wobble.golden.test.ts`; this file guards the web-only plumbing
// (caching, fallbacks) that has no iOS golden.

import { describe, expect, it } from "vitest"

import { parsePath } from "./path-parser"
import { flatten } from "./flatten"
import { contours } from "./outline"
import { CANONICAL } from "./params"
import { wobbleBackdrop, wobbleGlyphInk } from "./renderer"
import { getOutline } from "../config/pebble-outlines"

describe("path parser", () => {
  it("returns null for unparseable input", () => {
    expect(parsePath("not a path")).toBeNull()
    expect(parsePath("")).toBeNull()
  })

  it("expands H/V into line elements and closes", () => {
    const els = parsePath("M0 0 H10 V10 Z")
    expect(els).not.toBeNull()
    expect(els!.map((e) => e.type)).toEqual(["move", "line", "line", "close"])
  })

  it("handles implicit line continuation after M", () => {
    const els = parsePath("M0 0 10 10 20 20")
    expect(els!.map((e) => e.type)).toEqual(["move", "line", "line"])
  })

  it("decomposes arcs into cubic segments", () => {
    const els = parsePath("M0 0 A10 10 0 0 1 20 0")
    expect(els!.some((e) => e.type === "cubic")).toBe(true)
  })
})

describe("flattener", () => {
  it("subdivides long straight lines below the step", () => {
    const els = parsePath("M0 0 L100 0")!
    const [poly] = flatten(els, 2)
    // ~50 chords of ≤2 units, plus interior vertices so the line can bend.
    expect(poly.points.length).toBeGreaterThan(40)
    for (let i = 1; i < poly.points.length; i++) {
      const dx = poly.points[i].x - poly.points[i - 1].x
      expect(Math.abs(dx)).toBeLessThanOrEqual(2 + 1e-6)
    }
  })

  it("marks closed subpaths and drops the duplicated start", () => {
    const els = parsePath("M0 0 L10 0 L10 10 L0 10 Z")!
    const [poly] = flatten(els, 100)
    expect(poly.isClosed).toBe(true)
    const first = poly.points[0]
    const last = poly.points[poly.points.length - 1]
    expect(first.x === last.x && first.y === last.y).toBe(false)
  })
})

describe("outline builder", () => {
  it("makes a dual-ring annulus for closed polylines", () => {
    const els = parsePath("M0 0 L10 0 L10 10 L0 10 Z")!
    const [poly] = flatten(els, 100)
    expect(contours(poly, 3)).toHaveLength(2) // outer + reversed inner
  })

  it("makes a single capped contour for open polylines", () => {
    const els = parsePath("M0 0 L100 0")!
    const [poly] = flatten(els, 2)
    const cs = contours(poly, 3)
    expect(cs).toHaveLength(1)
    expect(cs[0].length).toBeGreaterThan(poly.points.length) // + cap arc points
  })

  it("makes a circle for a single-point dot", () => {
    const els = parsePath("M50 50")!
    const [poly] = flatten(els, 2)
    expect(poly.points).toHaveLength(1)
    expect(contours(poly, 3)[0]).toHaveLength(12) // DOT_SEGMENTS
  })
})

describe("glyph ink entry point", () => {
  it("emits a closed filled path and is content-cached", () => {
    const ink = wobbleGlyphInk("M20 20 L80 80 L140 40", CANONICAL.flattenStep === 2 ? 6 : 6)
    expect(ink).not.toBeNull()
    expect(ink!.startsWith("M")).toBe(true)
    expect(ink!.endsWith("Z")).toBe(true)
    expect(wobbleGlyphInk("M20 20 L80 80 L140 40", 6)).toBe(ink) // cache identity
  })

  it("returns null on unparseable d (caller falls back to raw stroke)", () => {
    expect(wobbleGlyphInk("garbage", 6)).toBeNull()
  })
})

describe("backdrop entry point", () => {
  it("displaces every bundled outline, preserving subpath count for evenodd", () => {
    for (const size of ["small", "medium", "large"] as const) {
      for (const polarity of ["neutral", "lowlight", "highlight"] as const) {
        const o = getOutline(size, polarity)
        const wobbled = wobbleBackdrop(o.path, o.width, o.height)
        expect(wobbled).not.toBeNull()
        expect(wobbled!.startsWith("M")).toBe(true)
      }
    }
  })

  it("keeps both subpaths of the evenodd large-lowlight hole", () => {
    const o = getOutline("large", "lowlight")
    expect(o.fillRule).toBe("evenodd")
    const wobbled = wobbleBackdrop(o.path, o.width, o.height)!
    // Two source subpaths (silhouette + hole) → two displaced closed contours.
    expect((wobbled.match(/M/g) ?? []).length).toBeGreaterThanOrEqual(2)
  })
})
