/**
 * The two fields every stone is built on, 256² cells each: the signed distance to
 * its outline and an inflated membrane (the dome). Both are slow to find, so they
 * ship found, in one small file (`public/lit-stones/first-look/fields-v2.bin`,
 * found once, never written again). A shape is unpacked the first time it is
 * drawn.
 */
import { SHAPES } from "./data/shapes"
import type { Intensity, Point, Polarity, ShapeField } from "./types"

export const FIELD_SIDE = 256
/** The square the fields cover, stone units. */
export const FIELD_SPAN = 3.2
const N = FIELD_SIDE
const SPAN = FIELD_SPAN
const CELL = SPAN / N
const CELLS = N * N
/** Order of the shapes inside the file. */
export const FIELD_SHAPES: ReadonlyArray<readonly [Intensity, Polarity]> = (["small", "medium", "large"] as const).flatMap(
  (size) => (["lowlight", "neutral", "highlight"] as const).map((polarity) => [size, polarity] as const),
)
const HEADER_BYTES = 9 * 2 * 8
/** Per shape: two bytes of membrane and two of nearest side for each cell. */
const SHAPE_BYTES = 4 * CELLS

export const DEFAULT_FIELDS_URL = "/lit-stones/first-look/fields-v2.bin"

let packed: ArrayBuffer | null = null
const fields = new Map<string, ShapeField>()
let loading: Promise<boolean> | null = null

/** The middle of a column, or of a row, in stone units. */
export const cellCentre = (i: number) => (i + 0.5) * CELL - SPAN / 2

/** Squared distance from a point to side `k` of the outline. */
export function squareTo(points: readonly Point[], k: number, x: number, y: number): number {
  const a = points[k]
  const b = points[k + 1 === points.length ? 0 : k + 1]
  const vx = b[0] - a[0]
  const vy = b[1] - a[1]
  const wx = x - a[0]
  const wy = y - a[1]
  let t = (wx * vx + wy * vy) / (vx * vx + vy * vy + 1e-12)
  t = t < 0 ? 0 : t > 1 ? 1 : t
  const ex = wx - t * vx
  const ey = wy - t * vy
  return ex * ex + ey * ey
}

/**
 * Finds the side of the outline nearest to every cell by walking along it from
 * the side its neighbour found. The walk stops in a local hollow, so it is wrong
 * where the nearest side jumps to the far wall: there `jump` puts it right. It
 * gets the side the walk ended on and gives the true one.
 */
export function walkOutline(points: readonly Point[], jump: (cell: number, side: number) => number, found: (cell: number, square: number) => void): void {
  const count = points.length
  let above = 0
  for (let row = 0; row < N; row++) {
    const y = cellCentre(row)
    let side = above
    for (let column = 0; column < N; column++) {
      const x = cellCentre(column)
      let best = squareTo(points, side, x, y)
      for (const step of [1, count - 1]) {
        for (;;) {
          const next = (side + step) % count
          const there = squareTo(points, next, x, y)
          if (there >= best) break
          best = there
          side = next
        }
      }
      const cell = row * N + column
      const right = jump(cell, side)
      if (right !== side) {
        side = right
        best = squareTo(points, side, x, y)
      }
      found(cell, best)
      if (column === 0) above = side
    }
  }
}

/** Marks the cells inside the outline (even-odd). */
export function insideOutline(points: readonly Point[]): Uint8Array {
  const count = points.length
  const inside = new Uint8Array(CELLS)
  for (let row = 0; row < N; row++) {
    const y = cellCentre(row)
    const crossings: number[] = []
    for (let k = 0; k < count; k++) {
      const a = points[k]
      const b = points[(k + 1) % count]
      if (a[1] > y !== b[1] > y) crossings.push(a[0] + ((y - a[1]) * (b[0] - a[0])) / (b[1] - a[1]))
    }
    for (let column = 0; column < N; column++) {
      const x = cellCentre(column)
      let left = 0
      for (const crossing of crossings) if (crossing < x) left++
      inside[row * N + column] = left & 1
    }
  }
  return inside
}

/** Both fields hold multiples of 1/10000. */
export const toTenThousandths = (value: number) => Math.round(value * 1e4)

const unzigzag = (code: number) => (code >>> 1) ^ -(code & 1)

function unpack(bytes: ArrayBuffer, index: number, points: readonly Point[]): Pick<ShapeField, "distance" | "membrane" | "centre"> {
  const header = new DataView(bytes, 0, HEADER_BYTES)
  const body = new Uint8Array(bytes, HEADER_BYTES + index * SHAPE_BYTES, SHAPE_BYTES)
  const code = (plane: number, i: number) => body[plane * CELLS + i] | (body[(plane + 1) * CELLS + i] << 8)

  const values = new Int16Array(CELLS)
  const membrane = new Float32Array(CELLS)
  for (let i = 0; i < CELLS; i++) {
    const x = i % N
    const left = x ? values[i - 1] : 0
    const up = i >= N ? values[i - N] : 0
    const upLeft = x && i >= N ? values[i - N - 1] : 0
    values[i] = left + up - upLeft + unzigzag(code(0, i))
    membrane[i] = values[i] / 1e4
  }

  const inside = insideOutline(points)
  const distance = new Float32Array(CELLS)
  walkOutline(
    points,
    (cell, side) => side + unzigzag(code(2, cell)),
    (cell, best) => {
      distance[cell] = toTenThousandths(Math.fround((inside[cell] ? 1 : -1) * Math.sqrt(best))) / 1e4
    },
  )
  return { distance, membrane, centre: [header.getFloat64(index * 16, true), header.getFloat64(index * 16 + 8, true)] }
}

/** The fields of an outline. They must have been loaded. */
export function shapeField(size: Intensity, polarity: Polarity): ShapeField {
  const key = `${size}:${polarity}`
  const hit = fields.get(key)
  if (hit) return hit
  if (!packed) throw new Error("stones: loadStoneFields() has not finished")

  const shape = SHAPES[size][polarity]
  const index = FIELD_SHAPES.findIndex(([s, p]) => s === size && p === polarity)
  const { distance, membrane, centre } = unpack(packed, index, shape.pts)
  const field: ShapeField = {
    distance,
    membrane,
    at: (x, y) => {
      const column = Math.max(0, Math.min(N - 1, Math.floor((x + SPAN / 2) / CELL)))
      const row = Math.max(0, Math.min(N - 1, Math.floor((y + SPAN / 2) / CELL)))
      return distance[row * N + column]
    },
    centre,
    width: shape.w,
    height: shape.h,
    points: shape.pts,
  }
  fields.set(key, field)
  return field
}

/**
 * Takes the file's bytes, already inflated. Little endian: nine optical centres
 * (float64 pairs), then four planes of 65536 bytes per shape.
 * - Low and high bytes of the membrane, in 1/10000, as the error of a guess made
 *   from the left, upper and upper-left cells.
 * - Low and high bytes of the jumps of `walkOutline`, almost all zero. With them
 *   the distance is exact, at a hundredth of the search.
 * Both are zigzag coded, which is what makes them compress.
 */
export function decodeFields(bytes: ArrayBuffer): void {
  const expected = HEADER_BYTES + 9 * SHAPE_BYTES
  if (bytes.byteLength !== expected) throw new Error(`stone fields: ${bytes.byteLength} bytes, expected ${expected}`)
  packed = bytes
  fields.clear()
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
    console.error("[stones] the fields did not load, no stone can be drawn:", error)
    loading = null
    return false
  }
}

/** Fetches the fields once. Await it before the first draw; without them (false) there is no stone to draw. */
export function loadStoneFields(url: string = DEFAULT_FIELDS_URL): Promise<boolean> {
  loading ??= fetchFields(url)
  return loading
}
