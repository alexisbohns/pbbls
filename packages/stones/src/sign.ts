/**
 * Any drawing as an engraved sign: a person's glyph or a domain's, as the
 * database keeps it, turned into short straight segments.
 *
 * Android runs a port of this file and iOS runs it in another engine, and all
 * must cut the same segments. So: only + - * / and sqrt, whose bits are the same
 * everywhere, and every coordinate is rounded to 1/10000 at the end.
 */
import { GLYPHS } from "./data/glyphs"
import { remember } from "./cache"
import type { GlyphName } from "./types"

type Pair = readonly [number, number]
export type Polyline = readonly Pair[]

/** A stroke as `glyphs.strokes` holds it. */
export interface GlyphStroke {
  d: string
  width?: number | null
}

export interface Sign {
  /** The drawing's content: same strokes, same key. Caches and kept pictures are filed under it. */
  key: string
  strokes: readonly Polyline[]
  /** Centre, half of the longest side, and sides of the drawing's box. */
  mx: number
  my: number
  half: number
  width: number
  height: number
  /** How long the drawing is compared to its size: 0 sparse, 1 dense. */
  density: number
  /** The open ends of the strokes that meet no other end: where a tool starts and stops. */
  ends: readonly Pair[]
}

/** The distance shader reads this many segments at most. */
export const MAX_SEGMENTS = 700
/** A drawing's longest side once read, whatever box it was drawn in. */
export const SIGN_SIDE = 160
/** The width a stroke is drawn with when it does not say. */
const PEN = 6
/** How far a flattened curve may run from the true one, in sign units: a fifth of a pixel on the largest stone. */
const FLATNESS = 0.1
/** A mark shorter than this has no room to taper: it keeps its full width to the end. */
const SHORT = 16
/** Radius of an engraved dot. */
const DOT = 5
/** Points read from one drawing at most, so that a broken one cannot freeze an app. */
const MAX_POINTS = 40000
const LARGEST = 1e6

const length2 = (x: number, y: number) => x * x + y * y
const distance = (a: Pair, b: Pair) => Math.sqrt(length2(a[0] - b[0], a[1] - b[1]))

function lengthOf(stroke: Polyline): number {
  let length = 0
  for (let i = 1; i < stroke.length; i++) length += distance(stroke[i], stroke[i - 1])
  return length
}

// ── Reading path data ──

type Curve = readonly [Pair, Pair, Pair]
interface Arc {
  rx: number
  ry: number
  /** Cosine and sine of the ellipse's turn. */
  cos: number
  sin: number
  large: boolean
  sweep: boolean
  to: Pair
}
type Piece = { to: Pair } | { curve: Curve } | { arc: Arc }
interface Path {
  from: Pair
  pieces: Piece[]
  width: number
}

const TOKEN = /[A-Za-z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?/g
/** Numbers each command takes. */
const TAKES: Readonly<Record<string, number>> = { M: 2, L: 2, H: 1, V: 1, Q: 4, T: 2, C: 6, S: 4, A: 7, Z: 0 }

/** Splits path data; an arc's two flags may be glued to what follows them (`a5 5 0 0110 0`). */
function tokens(d: string): string[] {
  const out: string[] = []
  let command = ""
  let index = 0
  for (const token of d.match(TOKEN) ?? []) {
    if (/^[A-Za-z]$/.test(token)) {
      command = token
      index = 0
      out.push(token)
      continue
    }
    let rest = token
    while (command === "a" || command === "A") {
      const place = index % 7
      if ((place !== 3 && place !== 4) || rest.length < 2) break
      out.push(rest[0])
      rest = rest.slice(1)
      index++
    }
    out.push(rest)
    index++
  }
  return out
}

/** The strokes of one path. What follows a mistake is left out, as a browser does. */
function readPath(d: string, width: number): Path[] {
  const list = tokens(d)
  const paths: Path[] = []
  let path: Path | null = null
  let at: Pair = [0, 0]
  let start: Pair = [0, 0]
  let command = ""
  /** The last control point and the kind of curve it belongs to, for S and T. */
  let control: Pair = [0, 0]
  let kind = ""
  let i = 0
  while (i < list.length) {
    if (/^[A-Za-z]$/.test(list[i])) command = list[i++]
    else if (command === "" || command === "Z" || command === "z") return paths
    const upper = command.toUpperCase()
    const takes = TAKES[upper]
    if (takes === undefined || i + takes > list.length) return paths
    const n: number[] = []
    for (let k = 0; k < takes; k++) n.push(Number(list[i + k]))
    if (!n.every((value) => Math.abs(value) <= LARGEST)) return paths
    i += takes
    const relative = command !== upper
    const ox = relative ? at[0] : 0
    const oy = relative ? at[1] : 0
    const pair = (k: number): Pair => [ox + n[k], oy + n[k + 1]]

    if (upper === "M") {
      at = pair(0)
      start = at
      path = null
      kind = ""
      // Pairs that follow a move are lines.
      command = relative ? "l" : "L"
      continue
    }
    if (!path) {
      path = { from: at, pieces: [], width }
      paths.push(path)
    }
    let next = ""
    if (upper === "Z") {
      path.pieces.push({ to: start })
      at = start
      path = null
    } else if (upper === "L" || upper === "H" || upper === "V") {
      at = upper === "L" ? pair(0) : upper === "H" ? [ox + n[0], at[1]] : [at[0], oy + n[0]]
      path.pieces.push({ to: at })
    } else if (upper === "A") {
      const turn = n[2] % 180
      // A turned ellipse is the one case that needs a sine; no editor of ours draws one.
      const angle = (turn * Math.PI) / 180
      const to = pair(5)
      path.pieces.push({
        arc: {
          rx: Math.abs(n[0]),
          ry: Math.abs(n[1]),
          cos: turn === 0 ? 1 : Math.cos(angle),
          sin: turn === 0 ? 0 : Math.sin(angle),
          large: n[3] !== 0,
          sweep: n[4] !== 0,
          to,
        },
      })
      at = to
    } else {
      const smooth = (kind === "C" && upper === "S") || (kind === "Q" && upper === "T")
      const mirrored: Pair = smooth ? [2 * at[0] - control[0], 2 * at[1] - control[1]] : at
      if (upper === "Q" || upper === "T") {
        const c = upper === "Q" ? pair(0) : mirrored
        const to = pair(upper === "Q" ? 2 : 0)
        // A quadratic is a cubic whose handles lie two thirds of the way.
        path.pieces.push({
          curve: [
            [at[0] + ((c[0] - at[0]) * 2) / 3, at[1] + ((c[1] - at[1]) * 2) / 3],
            [to[0] + ((c[0] - to[0]) * 2) / 3, to[1] + ((c[1] - to[1]) * 2) / 3],
            to,
          ],
        })
        control = c
        at = to
        next = "Q"
      } else {
        const first = upper === "C" ? pair(0) : mirrored
        const second = pair(upper === "C" ? 2 : 0)
        const to = pair(upper === "C" ? 4 : 2)
        path.pieces.push({ curve: [first, second, to] })
        control = second
        at = to
        next = "C"
      }
    }
    kind = next
  }
  return paths
}

// ── Flattening ──

/** Cuts a curve into equal steps, just enough of them to stay within `flatness`. */
function pushCurve(out: Pair[], from: Pair, [a, b, to]: Curve, flatness: number): void {
  const bend = Math.max(
    length2(from[0] - 2 * a[0] + b[0], from[1] - 2 * a[1] + b[1]),
    length2(a[0] - 2 * b[0] + to[0], a[1] - 2 * b[1] + to[1]),
  )
  const steps = Math.min(64, Math.max(1, Math.ceil(Math.sqrt((0.75 * Math.sqrt(bend)) / flatness))))
  for (let k = 1; k < steps; k++) {
    const t = k / steps
    const u = 1 - t
    const w0 = u * u * u
    const w1 = 3 * u * u * t
    const w2 = 3 * u * t * t
    const w3 = t * t * t
    out.push([w0 * from[0] + w1 * a[0] + w2 * b[0] + w3 * to[0], w0 * from[1] + w1 * a[1] + w2 * b[1] + w3 * to[1]])
  }
  out.push(to)
}

/** Cuts an arc by halving it, which needs no angle: the middle of two unit vectors is their sum, brought back to length 1. */
function pushArc(out: Pair[], from: Pair, { rx, ry, cos, sin, large, sweep, to }: Arc, flatness: number): void {
  const hx = (from[0] - to[0]) / 2
  const hy = (from[1] - to[1]) / 2
  if (rx === 0 || ry === 0 || (hx === 0 && hy === 0)) {
    out.push(to)
    return
  }
  // The chord in the frame where the ellipse is a unit circle.
  let ux = (cos * hx + sin * hy) / rx
  let uy = (cos * hy - sin * hx) / ry
  const reach = length2(ux, uy)
  // Radii too short to join the ends are widened.
  const grow = reach > 1 ? Math.sqrt(reach) : 1
  ux /= grow
  uy /= grow
  const side = Math.sqrt(Math.max(0, 1 / length2(ux, uy) - 1)) * (large === sweep ? -1 : 1)
  const cx = side * uy
  const cy = -side * ux
  const wide = rx * grow
  const tall = ry * grow
  const middleX = (from[0] + to[0]) / 2
  const middleY = (from[1] + to[1]) / 2
  const place = (x: number, y: number): Pair => {
    const px = wide * (x + cx)
    const py = tall * (y + cy)
    return [middleX + cos * px - sin * py, middleY + sin * px + cos * py]
  }
  const halve = (ax: number, ay: number, bx: number, by: number, far: boolean, depth: number): void => {
    let mx = ax + bx
    let my = ay + by
    const size = Math.sqrt(length2(mx, my))
    if (!far && (depth === 0 || Math.max(wide, tall) * (1 - size / 2) <= flatness)) return
    if (size < 1e-6) {
      mx = sweep ? -ay : ay
      my = sweep ? ax : -ax
    } else {
      mx /= far ? -size : size
      my /= far ? -size : size
    }
    halve(ax, ay, mx, my, false, depth - 1)
    out.push(place(mx, my))
    halve(mx, my, bx, by, false, depth - 1)
  }
  halve(ux - cx, uy - cy, -ux - cx, -uy - cy, large, 7)
  out.push(to)
}

function flattenPath({ from, pieces }: Path, flatness: number): Pair[] {
  const out: Pair[] = [from]
  for (const piece of pieces) {
    const last = out[out.length - 1]
    if ("curve" in piece) pushCurve(out, last, piece.curve, flatness)
    else if ("arc" in piece) pushArc(out, last, piece.arc, flatness)
    else out.push(piece.to)
    if (out.length > MAX_POINTS) break
  }
  return out
}

/** Left, top, right, bottom. */
function boxOf(strokes: readonly Polyline[]): [number, number, number, number] {
  let x0 = Infinity
  let y0 = Infinity
  let x1 = -Infinity
  let y1 = -Infinity
  for (const stroke of strokes) {
    for (const [x, y] of stroke) {
      if (x < x0) x0 = x
      if (x > x1) x1 = x
      if (y < y0) y0 = y
      if (y > y1) y1 = y
    }
  }
  return [x0, y0, x1, y1]
}

const sideOf = (strokes: readonly Polyline[]) => {
  const [x0, y0, x1, y1] = boxOf(strokes)
  return Math.max(x1 - x0, y1 - y0)
}

// ── Making it fit ──

/** Ramer, Douglas and Peucker: drops the points that lie within `tolerance` of the line without them. */
function simplify(stroke: Polyline, tolerance: number): Pair[] {
  const keep = stroke.map((_, i) => i === 0 || i === stroke.length - 1)
  const spans: Array<[number, number]> = [[0, stroke.length - 1]]
  for (let span = spans.pop(); span; span = spans.pop()) {
    const [first, last] = span
    const [ax, ay] = stroke[first]
    const vx = stroke[last][0] - ax
    const vy = stroke[last][1] - ay
    const long = length2(vx, vy)
    let most = tolerance * tolerance
    let at = -1
    for (let i = first + 1; i < last; i++) {
      const wx = stroke[i][0] - ax
      const wy = stroke[i][1] - ay
      const t = long === 0 ? 0 : Math.max(0, Math.min(1, (wx * vx + wy * vy) / long))
      const off = length2(wx - t * vx, wy - t * vy)
      if (off > most) {
        most = off
        at = i
      }
    }
    if (at < 0) continue
    keep[at] = true
    spans.push([first, at], [at, last])
  }
  return stroke.filter((_, i) => keep[i])
}

const segmentsOf = (strokes: readonly Polyline[]) => strokes.reduce((sum, stroke) => sum + Math.max(0, stroke.length - 1), 0)

/** Too many segments: every stroke gets a little coarser, together, until they fit. Nothing is cut off. */
function fit(strokes: readonly Polyline[]): readonly Polyline[] {
  let out = strokes
  for (let tolerance = FLATNESS; segmentsOf(out) > MAX_SEGMENTS && tolerance < SIGN_SIDE / 8; tolerance *= 1.25) {
    out = strokes.map((stroke) => simplify(stroke, tolerance))
  }
  if (segmentsOf(out) <= MAX_SEGMENTS) return out
  // More strokes than segments: the longest stay, in the order they were drawn.
  const kept = new Set(
    out
      .map((stroke, i) => ({ i, long: lengthOf(stroke) }))
      .sort((a, b) => b.long - a.long || a.i - b.i)
      .slice(0, Math.floor(MAX_SEGMENTS / 2))
      .map(({ i }) => i),
  )
  return out.filter((_, i) => kept.has(i)).map((stroke) => (stroke.length > 3 ? [stroke[0], stroke[stroke.length >> 1], stroke[stroke.length - 1]] : stroke))
}

/** A dot is a small filled disc: its middle and its rim, one stroke. */
function disc([x, y]: Pair): Polyline {
  const near = DOT * 0.5
  const far = DOT * 0.8660254
  const rim: Pair[] = [
    [DOT, 0],
    [far, near],
    [near, far],
    [0, DOT],
    [-near, far],
    [-far, near],
    [-DOT, 0],
    [-far, -near],
    [-near, -far],
    [0, -DOT],
    [near, -far],
    [far, -near],
    [DOT, 0],
  ]
  return [[x, y], ...rim.map(([dx, dy]): Pair => [x + dx, y + dy])]
}

// ── The sign ──

/** Two 32-bit FNV-1a sums over the coordinates in 1/10000. */
function keyOf(strokes: readonly Polyline[]): string {
  let a = 0x811c9dc5
  let b = 0x9747b28c
  const mix = (word: number) => {
    for (const part of [word & 0xffff, word >>> 16]) {
      a = Math.imul(a ^ part, 16777619)
      b = Math.imul(b ^ part, 16777619) ^ (b >>> 15)
    }
  }
  for (const stroke of strokes) {
    mix(0x7fffffff)
    for (const [x, y] of stroke) {
      mix(Math.floor(x * 10000 + 0.5) | 0)
      mix(Math.floor(y * 10000 + 0.5) | 0)
    }
  }
  const hex = (word: number) => (word >>> 0).toString(16).padStart(8, "0")
  return hex(a) + hex(b)
}

function freeEnds(strokes: readonly Polyline[], short: number): Pair[] {
  const ends: Pair[] = []
  for (const stroke of strokes) {
    if (stroke.length < 2) continue
    const first = stroke[0]
    const last = stroke[stroke.length - 1]
    // A closed stroke has no end.
    if (distance(first, last) < 4 || lengthOf(stroke) < short) continue
    ends.push(first, last)
  }
  return ends.filter((end, i) => ends.every((other, j) => i === j || distance(end, other) > 4))
}

/** The measures of a drawing already made of points. `lines` leaves the dots' discs out: no tool lifts there. */
function measure(strokes: readonly Polyline[], short: number, lines = strokes): Sign {
  const [x0, y0, x1, y1] = boxOf(strokes)
  const half = Math.max(x1 - x0, y1 - y0) / 2 || 1
  let length = 0
  for (const stroke of strokes) {
    for (let i = 1; i < stroke.length; i++) length += distance(stroke[i], stroke[i - 1])
  }
  return {
    key: keyOf(strokes),
    strokes,
    mx: (x0 + x1) / 2,
    my: (y0 + y1) / 2,
    half,
    width: x1 - x0,
    height: y1 - y0,
    density: Math.min(1, Math.max(0, (length / half - 3) / 10)),
    ends: freeEnds(lines, short),
  }
}

function read(strokes: readonly GlyphStroke[]): Sign | null {
  const paths: Path[] = []
  for (const stroke of strokes) {
    if (typeof stroke?.d !== "string") continue
    const { width } = stroke
    paths.push(...readPath(stroke.d, typeof width === "number" && width > 0 && width <= LARGEST ? width : PEN))
  }
  if (!paths.length) return null

  // The drawing's own size first, handles included: how fine to cut depends on it.
  const rough = sideOf(
    paths.map(({ from, pieces }) => [from, ...pieces.flatMap((p) => ("curve" in p ? p.curve : "arc" in p ? [p.arc.to] : [p.to]))]),
  )
  const flatness = Math.max(rough, 1e-3) * (FLATNESS / SIGN_SIDE)
  let points = 0
  const drawn: Array<{ stroke: Pair[]; width: number }> = []
  for (const path of paths) {
    const stroke = flattenPath(path, flatness)
    points += stroke.length
    if (points > MAX_POINTS) break
    drawn.push({ stroke, width: path.width })
  }
  if (!drawn.length) return null

  // Every sign is brought to one size, so that nothing depends on the box it was drawn in.
  const [x0, y0, x1, y1] = boxOf(drawn.map(({ stroke }) => stroke))
  const side = Math.max(x1 - x0, y1 - y0)
  // No larger than the pen that drew it: the whole drawing is one dot.
  if (side <= Math.max(...drawn.map(({ width }) => width))) {
    const dot = measure([disc([0, 0])], SHORT, [])
    // As large as in a drawing, where its rim and its middle still meet: a larger one would be a ring.
    return { ...dot, half: SIGN_SIDE / 2.2, density: 0 }
  }
  const scale = SIGN_SIDE / side
  const round = (value: number) => Math.floor(value * 10000 + 0.5) / 10000
  const place = ([x, y]: Pair): Pair => [round((x - x0) * scale), round((y - y0) * scale)]

  const lines: Polyline[] = []
  /** Index in `lines` of the strokes that are only a touch of the pen. */
  const dots = new Set<number>()
  for (const { stroke, width } of drawn) {
    const box = boxOf([stroke])
    const long = Math.max(box[2] - box[0], box[3] - box[1])
    if (long <= width / 2) {
      const middle = place([(box[0] + box[2]) / 2, (box[1] + box[3]) / 2])
      dots.add(lines.length)
      lines.push([middle, middle])
      continue
    }
    const placed: Pair[] = []
    for (const point of stroke) {
      const next = place(point)
      const last = placed[placed.length - 1]
      if (!last || last[0] !== next[0] || last[1] !== next[1]) placed.push(next)
    }
    lines.push(placed)
  }
  const fitted = fit(lines)
  // With too many dots for their discs, each stays a point: a dent as wide as the groove.
  const roomy = fitted.length === lines.length && segmentsOf(fitted) + dots.size * 12 <= MAX_SEGMENTS
  return measure(roomy ? fitted.map((line, i) => (dots.has(i) ? disc(line[0]) : line)) : fitted, SHORT, fitted)
}

const drawings = new Map<string, { sign: Sign | null }>()

/** The sign of a drawing, or null when there is nothing in it to engrave. Never throws. */
export function signFrom(strokes: readonly GlyphStroke[] | null | undefined): Sign | null {
  if (!strokes?.length) return null
  return remember(drawings, JSON.stringify(strokes), 64, () => ({ sign: read(strokes) })).sign
}

const named = new Map<GlyphName, Sign>()

/** One of the nine signs of the blog's stones, kept to the bit. */
export function namedSign(name: GlyphName): Sign {
  let sign = named.get(name)
  if (!sign) {
    sign = measure(GLYPHS[name], 0)
    named.set(name, sign)
  }
  return sign
}

/**
 * The drawing as the distance shader reads it: four numbers per segment (from,
 * to, in half drawings, y up) and how far along the drawing each one lies.
 */
export function signSegments({ strokes, mx, my, half }: Sign): { segments: number[]; along: number[] } {
  const total = strokes.reduce((sum, stroke) => sum + lengthOf(stroke), 0) || 1
  const segments: number[] = []
  const along: number[] = []
  let drawn = 0
  for (const stroke of strokes) {
    for (let i = 1; i < stroke.length; i++) {
      const [a, b] = [stroke[i - 1], stroke[i]]
      segments.push((a[0] - mx) / half, -(a[1] - my) / half, (b[0] - mx) / half, -(b[1] - my) / half)
      const next = drawn + distance(a, b)
      along.push(drawn / total, next / total)
      drawn = next
    }
  }
  return { segments, along }
}
