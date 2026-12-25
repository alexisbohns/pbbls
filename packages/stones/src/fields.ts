/**
 * The two fields every stone is built on: the signed distance to its outline and
 * an inflated membrane (the dome). The distance is quick to compute from the
 * outline; the membrane is a slow relaxation, so it ships precomputed in one
 * small binary (`fields/fields-v1.bin`, copied into each app). Without the binary the same
 * membrane is solved here, only slower.
 */
import { SHAPES } from "./data/shapes"
import type { Intensity, Point, Polarity, ShapeField } from "./types"

const N = 256
const SPAN = 3.2
const CELL = SPAN / N
const CELLS = N * N
/** Order of the shapes inside the binary. */
const SIZES: readonly Intensity[] = ["small", "medium", "large"]
const POLARITIES: readonly Polarity[] = ["lowlight", "neutral", "highlight"]
const HEADER_BYTES = 9 * 2 * 8

export const DEFAULT_FIELDS_URL = "/lit-stones/fields-v1.bin"

interface Precomputed {
  membrane: Float32Array
  centre: Point
}

const precomputed = new Map<string, Precomputed>()
const fields = new Map<string, ShapeField>()
let loading: Promise<boolean> | null = null

/** Signed distance from every cell centre to the outline (even-odd inside). */
function distanceField(points: readonly Point[]): Float32Array {
  const count = points.length
  const distance = new Float32Array(CELLS)
  for (let row = 0; row < N; row++) {
    const y = (row + 0.5) * CELL - SPAN / 2
    const crossings: number[] = []
    for (let k = 0; k < count; k++) {
      const a = points[k]
      const b = points[(k + 1) % count]
      if (a[1] > y !== b[1] > y) crossings.push(a[0] + ((y - a[1]) * (b[0] - a[0])) / (b[1] - a[1]))
    }
    crossings.sort((a, b) => a - b)
    for (let column = 0; column < N; column++) {
      const x = (column + 0.5) * CELL - SPAN / 2
      let nearest = 1e9
      for (let k = 0; k < count; k++) {
        const a = points[k]
        const b = points[k + 1 === count ? 0 : k + 1]
        const vx = b[0] - a[0]
        const vy = b[1] - a[1]
        const wx = x - a[0]
        const wy = y - a[1]
        let t = (wx * vx + wy * vy) / (vx * vx + vy * vy + 1e-12)
        t = t < 0 ? 0 : t > 1 ? 1 : t
        const ex = wx - t * vx
        const ey = wy - t * vy
        const square = ex * ex + ey * ey
        if (square < nearest) nearest = square
      }
      let left = 0
      for (const crossing of crossings) {
        if (crossing < x) left++
      }
      distance[row * N + column] = (left & 1 ? 1 : -1) * Math.sqrt(nearest)
    }
  }
  return distance
}

/** Poisson membrane over the inside of the outline, normalised to 1 at the summit. */
function solveMembrane(d: Float32Array): Float32Array {
  const u = new Float32Array(CELLS)
  const inner: number[] = []
  for (let k = 0; k < CELLS; k++) {
    if (d[k] > 0) {
      inner.push(k)
      u[k] = d[k] * 1.2
    }
  }
  // A neighbour outside the outline is mirrored, so the membrane meets zero on the line itself.
  const neighbour = (k: number, q: number) =>
    d[q] > 0 ? u[q] : u[k] * Math.max(d[q] / Math.max(d[k], 0.25 * CELL), -3)
  const sweep = (k: number, omega: number) => {
    const target = (neighbour(k, k - 1) + neighbour(k, k + 1) + neighbour(k, k - N) + neighbour(k, k + N) + CELL * CELL * 4) / 4
    u[k] += omega * (target - u[k])
    if (u[k] < 0) u[k] = 0
  }
  // Over-relaxation to converge, then plain sweeps in alternating order: the
  // residue left by the first would ripple a polished dome.
  for (let pass = 0; pass < 420; pass++) {
    for (let i = 0; i < inner.length; i++) sweep(inner[i], 1.955)
  }
  for (let pass = 0; pass < 60; pass++) {
    if (pass & 1) {
      for (let i = inner.length - 1; i >= 0; i--) sweep(inner[i], 1)
    } else {
      for (let i = 0; i < inner.length; i++) sweep(inner[i], 1)
    }
  }
  let summit = 0
  for (const k of inner) summit = Math.max(summit, u[k])
  for (const k of inner) u[k] /= summit

  // Rim: u = K·d, with K = u/d diffused outward from the reliable interior, so
  // the wall has no staircase.
  const ratio = new Float32Array(CELLS)
  const band: number[] = []
  for (let k = N; k < CELLS - N; k++) {
    if (d[k] > 6 * CELL) ratio[k] = u[k] / d[k]
    else if (d[k] > -7 * CELL) band.push(k)
  }
  for (let pass = 0; pass < 140; pass++) {
    for (const k of band) {
      let sum = 0
      let n = 0
      for (const q of [k - 1, k + 1, k - N, k + N, k - N - 1, k - N + 1, k + N - 1, k + N + 1]) {
        if (ratio[q] > 0) {
          sum += ratio[q]
          n++
        }
      }
      if (n) ratio[k] = sum / n
    }
  }
  for (const k of band) {
    const w = Math.max(0, Math.min(1, (d[k] / CELL - 2) / 4))
    u[k] = d[k] > 0 ? u[k] * w + ratio[k] * d[k] * (1 - w) : ratio[k] * d[k]
  }
  return u
}

/** The optical centre: where the dome weighs. */
function opticalCentre(distance: Float32Array, membrane: Float32Array): Point {
  const coordinate = (i: number) => (i + 0.5) * CELL - SPAN / 2
  let sx = 0
  let sy = 0
  let sw = 0
  for (let k = 0; k < CELLS; k++) {
    if (distance[k] <= 0) continue
    const weight = membrane[k] * membrane[k]
    sx += coordinate(k % N) * weight
    sy += coordinate((k / N) | 0) * weight
    sw += weight
  }
  return [sx / sw, sy / sw]
}

export function shapeField(size: Intensity, polarity: Polarity): ShapeField {
  const key = `${size}:${polarity}`
  const hit = fields.get(key)
  if (hit) return hit

  const shape = SHAPES[size][polarity]
  const distance = distanceField(shape.pts)
  const ready = precomputed.get(key)
  if (ready) {
    // The precomputed membrane was solved against distances rounded to 1e-4.
    for (let i = 0; i < CELLS; i++) distance[i] = Math.round(distance[i] * 1e4) / 1e4
  }
  const membrane = ready ? ready.membrane : solveMembrane(distance)
  const field: ShapeField = {
    distance,
    membrane,
    at: (x, y) => {
      const column = Math.max(0, Math.min(N - 1, Math.floor((x + SPAN / 2) / CELL)))
      const row = Math.max(0, Math.min(N - 1, Math.floor((y + SPAN / 2) / CELL)))
      return distance[row * N + column]
    },
    centre: ready ? ready.centre : opticalCentre(distance, membrane),
    width: shape.w,
    height: shape.h,
    points: shape.pts,
  }
  fields.set(key, field)
  return field
}

/**
 * Binary layout, little endian: nine optical centres (float64 pairs), then for
 * each shape 65536 low bytes and 65536 high bytes. Each value is the membrane
 * in 1/10000, predicted from its left, upper and upper-left neighbours; only the
 * zigzag-coded error is stored, which is what makes it compress.
 */
export function decodeFields(bytes: ArrayBuffer): void {
  const expected = HEADER_BYTES + 9 * 2 * CELLS
  if (bytes.byteLength !== expected) throw new Error(`stone fields: ${bytes.byteLength} bytes, expected ${expected}`)
  const header = new DataView(bytes, 0, HEADER_BYTES)
  const body = new Uint8Array(bytes, HEADER_BYTES)
  let index = 0
  for (const size of SIZES) {
    for (const polarity of POLARITIES) {
      const offset = index * 2 * CELLS
      const values = new Int16Array(CELLS)
      const membrane = new Float32Array(CELLS)
      for (let i = 0; i < CELLS; i++) {
        const code = body[offset + i] | (body[offset + CELLS + i] << 8)
        const error = (code >>> 1) ^ -(code & 1)
        const x = i % N
        const left = x ? values[i - 1] : 0
        const up = i >= N ? values[i - N] : 0
        const upLeft = x && i >= N ? values[i - N - 1] : 0
        values[i] = left + up - upLeft + error
        membrane[i] = values[i] / 10000
      }
      const centre: Point = [header.getFloat64(index * 16, true), header.getFloat64(index * 16 + 8, true)]
      precomputed.set(`${size}:${polarity}`, { membrane, centre })
      index++
    }
  }
}

async function fetchFields(url: string): Promise<boolean> {
  try {
    const response = await fetch(url)
    if (!response.ok || !response.body) throw new Error(`HTTP ${response.status}`)
    // Gzipped in the file itself: hosts do not compress every binary type.
    const stream = response.body.pipeThrough(new DecompressionStream("gzip"))
    decodeFields(await new Response(stream).arrayBuffer())
    return true
  } catch (error) {
    console.warn("[stones] precomputed fields unavailable, solving on the fly", error)
    loading = null
    return false
  }
}

/** Fetches the precomputed membranes once. Await it before the first draw. */
export function loadStoneFields(url: string = DEFAULT_FIELDS_URL): Promise<boolean> {
  loading ??= fetchFields(url)
  return loading
}
