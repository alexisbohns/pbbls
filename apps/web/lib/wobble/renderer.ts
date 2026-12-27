// Per-surface entry points for the wobble experiment. Derives per-surface
// params/half-widths, runs parse → flatten → outline/displace, and memoizes the
// result content-keyed by the source string — the whole flatten/outline/
// displace cost is paid once per artwork, never per render. Pure and SSR-safe
// (no DOM).

import { buildInk, displaceCenterlines, displaceFilledContours } from "./outline"
import { flatten } from "./flatten"
import { parsePath } from "./path-parser"
import { CANONICAL, SEED, scaledParams } from "./params"
import { SVGTurbulence } from "./turbulence"

// One noise field for the whole app: the static look is seed 3 (§1).
const noise = new SVGTurbulence(SEED)

// ── Content-keyed caches ────────────────────────────────────────────

type Cache<T> = {
  get(key: string): T | undefined
  set(key: string, value: T): void
}

// Bounded, insertion-ordered LRU. Keys are content strings: collision-proof,
// and a few KB per key is negligible next to the cached output.
function makeCache<T>(limit: number): Cache<T> {
  const map = new Map<string, T>()
  return {
    get(key) {
      const value = map.get(key)
      if (value !== undefined) {
        map.delete(key)
        map.set(key, value)
      }
      return value
    },
    set(key, value) {
      if (map.has(key)) map.delete(key)
      map.set(key, value)
      if (map.size > limit) {
        const oldest = map.keys().next().value
        if (oldest !== undefined) map.delete(oldest)
      }
    },
  }
}

const glyphCache = makeCache<string | null>(512)
const backdropCache = makeCache<string | null>(32)

// ── Glyph strokes (thumbnails, carve committed strokes, pills) ──────

/**
 * Wobbled filled ink for one raw glyph stroke in the 200-box space. Returns
 * null when the `d` doesn't parse or nothing renders (caller falls back to the
 * plain stroke).
 */
export function wobbleGlyphInk(d: string, width: number): string | null {
  const key = `${width}|${d}`
  const cached = glyphCache.get(key)
  if (cached !== undefined) return cached

  let ink: string | null = null
  const elements = parsePath(d)
  if (elements) {
    const polylines = flatten(elements, CANONICAL.flattenStep)
    if (polylines.length > 0) {
      ink = buildInk(polylines, width / 2, noise, CANONICAL) || null
    }
  }
  glyphCache.set(key, ink)
  return ink
}

/**
 * A raw glyph stroke's wobbled centerline, still a stroke: for the seals,
 * which draw their glyph at one constant on-screen weight. `side` is the glyph's
 * own viewBox side, so the wobble reads the same whatever the glyph's space.
 * Returns null when the `d` doesn't parse (caller falls back to the plain d).
 */
export function wobbleGlyphLine(d: string, side: number): string | null {
  const key = `line|${side}|${d}`
  const cached = glyphCache.get(key)
  if (cached !== undefined) return cached

  let line: string | null = null
  const elements = parsePath(d)
  if (elements) {
    const params = scaledParams(side, side)
    line = displaceCenterlines(flatten(elements, params.flattenStep), noise, params) || null
  }
  glyphCache.set(key, line)
  return line
}

// ── Backdrop silhouettes (pebble-outlines.ts) ───────────────────────

/**
 * Wobbled backdrop silhouette `d`: closed-contour displacement only (the
 * silhouette is already a fill region). Multi-subpath assets (the evenodd
 * `large-lowlight` hole) displace every subpath, so evenodd still carves the
 * hole. Returns null on parse failure (caller falls back to the flat path).
 */
export function wobbleBackdrop(path: string, width: number, height: number): string | null {
  const key = `${width}x${height}|${path}`
  const cached = backdropCache.get(key)
  if (cached !== undefined) return cached

  let out: string | null = null
  const elements = parsePath(path)
  if (elements) {
    const params = scaledParams(width, height)
    const polylines = flatten(elements, params.flattenStep)
    out = displaceFilledContours(polylines, noise, params) || null
  }
  backdropCache.set(key, out)
  return out
}
