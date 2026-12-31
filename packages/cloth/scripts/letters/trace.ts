/**
 * The centre lines of a written sign, from its picture: what a needle follows
 * to write it in one thread. The ink is worn down to a line a pixel wide, then
 * the places where that line lies are put right: a pen's crossing pulls it
 * aside, a square end splits it, and a sharp corner stops it short.
 */
export interface Ink {
  width: number
  height: number
  /** 1 where there is ink. */
  on: Uint8Array
}

type Point = readonly [number, number]
export type Line = Point[]

const apart = (a: Point, b: Point) => Math.hypot(a[0] - b[0], a[1] - b[1])
const lengthOf = (line: Line) => line.slice(1).reduce((sum, at, i) => sum + apart(at, line[i]), 0)

// ── The ink ──

/** Squared distance of every pixel to the nearest one without ink (Felzenszwalb's two passes). */
function depths({ width, height, on }: Ink): Float64Array {
  const far = Float64Array.from(on, (ink) => (ink ? 1e12 : 0))
  const pass = (count: number, start: number, step: number) => {
    const f = Float64Array.from({ length: count }, (_, i) => far[start + i * step])
    const at = new Int32Array(count)
    const from = new Float64Array(count + 1).fill(-Infinity)
    let k = 0
    from[1] = Infinity
    for (let q = 1; q < count; q++) {
      const meets = () => (f[q] + q * q - f[at[k]] - at[k] ** 2) / (2 * (q - at[k]))
      let s = meets()
      while (k > 0 && s <= from[k]) {
        k--
        s = meets()
      }
      k++
      at[k] = q
      from[k] = s
      from[k + 1] = Infinity
    }
    k = 0
    for (let q = 0; q < count; q++) {
      while (from[k + 1] < q) k++
      far[start + q * step] = (q - at[k]) ** 2 + f[at[k]]
    }
  }
  for (let x = 0; x < width; x++) pass(height, x, width)
  for (let y = 0; y < height; y++) pass(width, y * width, 1)
  return far.map(Math.sqrt)
}

/** The separate pieces of ink, each as large as the whole picture. */
export function piecesOf({ width, height, on }: Ink): Ink[] {
  const left = Uint8Array.from(on)
  const pieces: Ink[] = []
  for (let start = 0; start < left.length; start++) {
    if (!left[start]) continue
    const piece = new Uint8Array(on.length)
    const queue = [start]
    left[start] = 0
    for (let at = queue.pop(); at !== undefined; at = queue.pop()) {
      piece[at] = 1
      for (const step of [-1, 1, -width, width, -width - 1, -width + 1, width - 1, width + 1]) {
        if (!left[at + step]) continue
        left[at + step] = 0
        queue.push(at + step)
      }
    }
    pieces.push({ width, height, on: piece })
  }
  return pieces
}

/** The middle of a round spot, or null for anything a line can follow. */
function dotOf({ width, on }: Ink, largest: number): Point | null {
  let [x, y, count, left, right, top, foot] = [0, 0, 0, Infinity, -Infinity, Infinity, -Infinity]
  on.forEach((ink, at) => {
    if (!ink) return
    const [i, j] = [at % width, Math.floor(at / width)]
    x += i
    y += j
    count++
    left = Math.min(left, i)
    right = Math.max(right, i + 1)
    top = Math.min(top, j)
    foot = Math.max(foot, j + 1)
  })
  const [wide, high] = [right - left, foot - top]
  const round = Math.max(wide, high) <= largest && Math.max(wide, high) / Math.min(wide, high) < 1.35 && count / (wide * high) > 0.7
  return round ? [x / count + 0.5, y / count + 0.5] : null
}

/** Zhang and Suen: takes the edge off, again and again, until a line is left. */
function worn({ width, height, on }: Ink): Uint8Array {
  const ink = Uint8Array.from(on)
  const around = [-width, -width + 1, 1, width + 1, width, width - 1, -1, -width - 1]
  let left = Array.from({ length: width * height }, (_, at) => at).filter((at) => ink[at])
  for (let changed = true; changed; ) {
    changed = false
    for (const second of [false, true]) {
      const gone: number[] = []
      for (const at of left) {
        const n = around.map((step) => ink[at + step])
        const count = n.reduce((sum, one) => sum + one, 0)
        if (count < 2 || count > 6) continue
        if (n.filter((one, i) => !one && n[(i + 1) % 8]).length !== 1) continue
        const keeps = second ? n[0] * n[2] * n[6] || n[0] * n[4] * n[6] : n[0] * n[2] * n[4] || n[2] * n[4] * n[6]
        if (!keeps) gone.push(at)
      }
      for (const at of gone) ink[at] = 0
      left = left.filter((at) => ink[at])
      changed ||= gone.length > 0
    }
  }
  return ink
}

// ── The lines and where they meet ──

interface Branch {
  line: Line
  /** The meeting at each end, -1 at a free end. */
  ends: [number, number]
}
interface Meeting {
  at: Point
  /** How far the ink goes around it. */
  reach: number
}

function graphOf(ink: Uint8Array, width: number, depth: Float64Array): { branches: Branch[]; meetings: Meeting[] } {
  const straight = [-width, 1, width, -1]
  const slant: ReadonlyArray<readonly [number, number, number]> = [
    [-width + 1, -width, 1], [width + 1, width, 1], [width - 1, width, -1], [-width - 1, -width, -1],
  ]
  // A corner of two steps is not a third way.
  const next = (at: number) => [
    ...straight.filter((step) => ink[at + step]),
    ...slant.filter(([step, a, b]) => ink[at + step] && !ink[at + a] && !ink[at + b]).map(([step]) => step),
  ].map((step) => at + step)
  const place = (at: number): Point => [(at % width) + 0.5, Math.floor(at / width) + 0.5]
  const all: number[] = []
  ink.forEach((one, at) => one && all.push(at))
  const ways = new Map(all.map((at) => [at, next(at)]))
  const crossing = all.filter((at) => (ways.get(at)?.length ?? 0) > 2)

  // Crossings that lie in the same blot of ink are one meeting.
  const home = new Map<number, number>()
  const groups: number[][] = []
  for (const at of crossing) {
    if (home.has(at)) continue
    const group = [at]
    home.set(at, groups.length)
    for (let i = 0; i < group.length; i++) {
      for (const other of crossing) {
        if (home.has(other) || apart(place(group[i]), place(other)) > 0.95 * Math.min(depth[group[i]], depth[other])) continue
        home.set(other, groups.length)
        group.push(other)
      }
    }
    groups.push(group)
  }
  const meetings = groups.map((group): Meeting => {
    const places = group.map(place)
    const at: Point = [places.reduce((sum, [x]) => sum + x, 0) / group.length, places.reduce((sum, [, y]) => sum + y, 0) / group.length]
    return { at, reach: Math.max(...group.map((one, i) => depth[one] + apart(places[i], at) * 0.5)) }
  })

  const seen = new Set<number>()
  const branches: Branch[] = []
  const follow = (from: number, to: number) => {
    const line = [place(from), place(to)]
    let [before, at] = [from, to]
    while (!home.has(at)) {
      seen.add(at)
      const on = ways.get(at)?.find((one) => one !== before && (one === from || !seen.has(one)))
      if (on === undefined) break
      line.push(place(on))
      ;[before, at] = [at, on]
      if (at === from) break
    }
    return { line, last: at }
  }
  for (const start of crossing) {
    for (const way of ways.get(start) ?? []) {
      if (seen.has(way) || home.has(way)) continue
      const { line, last } = follow(start, way)
      branches.push({ line, ends: [home.get(start) ?? -1, home.get(last) ?? -1] })
    }
  }
  for (const start of all.filter((at) => !home.has(at) && ways.get(at)?.length === 1)) {
    if (seen.has(start)) continue
    seen.add(start)
    const way = ways.get(start)?.[0]
    if (way === undefined) continue
    const { line, last } = follow(start, way)
    branches.push({ line, ends: [-1, home.get(last) ?? -1] })
  }
  // Rings that meet nothing.
  for (const start of all.filter((at) => !home.has(at))) {
    if (seen.has(start)) continue
    seen.add(start)
    const way = ways.get(start)?.[0]
    if (way !== undefined) branches.push({ line: follow(start, way).line, ends: [-1, -1] })
  }
  return { branches, meetings }
}

/**
 * A free end is no line of its own when it adds less than this to the blot it
 * leaves: it is the corner of a square end. The tip past a sharp angle goes farther.
 */
const SPUR = 0.45
const TIP = 2.2
/** The angles that have such a tip: any under the first, and under the second when it thins to its end. */
const SHARP = [Math.cos((60 * Math.PI) / 180), Math.cos((75 * Math.PI) / 180)]

/** Where a branch heads once it is out of a meeting, whose blot bends it. */
function heading({ line, ends }: Branch, home: number, { at, reach }: Meeting): Point {
  const out = ends[0] === home ? line : [...line].reverse()
  const beyond = (far: number) => out.find((point) => apart(point, at) > far * reach)
  const last = beyond(4) ?? out[out.length - 1]
  const first = beyond(1.25) ?? at
  const long = apart(last, first)
  return long ? [(last[0] - first[0]) / long, (last[1] - first[1]) / long] : [0, 0]
}

function withoutSpurs(branches: Branch[], meetings: Meeting[], depthAt: (at: Point) => number): Branch[] {
  return branches.filter(({ line, ends }) => {
    const [from, to] = ends
    if (from === to && from >= 0) return lengthOf(line) > 2 * meetings[from].reach
    if ((from < 0) === (to < 0)) return true
    const home = Math.max(from, to)
    const { at, reach } = meetings[home]
    const tip = from < 0 ? line[0] : line[line.length - 1]
    const middle = line[Math.floor(line.length / 2)]
    const [u, v, more] = branches.filter((one) => one.line !== line && one.ends.includes(home)).map((one) => heading(one, home, meetings[home]))
    const thins = depthAt(tip) < 0.72 * depthAt(middle)
    const sharp = u && v && !more && u[0] * v[0] + u[1] * v[1] > SHARP[thins ? 1 : 0]
    return apart(tip, at) + depthAt(tip) - reach > (sharp ? TIP : SPUR) * reach
  })
}

// ── Putting the meetings right ──

/** One end of a branch, cut where the blot no longer bends it, and where it was heading. */
interface Cut {
  branch: number
  end: 0 | 1
  at: Point
  way: Point
}

function cutOf(line: Line, by: number, look: number): { line: Line; at: Point; way: Point } {
  let i = 0
  for (let run = 0; i < line.length - 2 && run < by; i++) run += apart(line[i], line[i + 1])
  const rest = line.slice(i)
  let j = 0
  for (let run = 0; j < rest.length - 1 && run < look; j++) run += apart(rest[j], rest[j + 1])
  // Its heading at the cut: a bend goes on bending as it did.
  const [a, m, b] = [rest[0], rest[Math.floor(j / 2)], rest[j]]
  const first = Math.atan2(a[1] - m[1], a[0] - m[0])
  const second = Math.atan2(m[1] - b[1], m[0] - b[0])
  const turn = Math.atan2(Math.sin(first - second), Math.cos(first - second))
  const heading = first + Math.max(-0.3, Math.min(0.3, turn / 2))
  return { line: rest, at: a, way: [Math.cos(heading), Math.sin(heading)] }
}

function crossing(a: Point, u: Point, b: Point, v: Point): { point: Point; along: number; other: number } | null {
  const across = u[0] * v[1] - u[1] * v[0]
  if (Math.abs(across) < 0.12) return null
  const along = ((b[0] - a[0]) * v[1] - (b[1] - a[1]) * v[0]) / across
  const other = ((b[0] - a[0]) * u[1] - (b[1] - a[1]) * u[0]) / across
  return { point: [a[0] + u[0] * along, a[1] + u[1] * along], along, other }
}

function bridge(a: Point, u: Point, b: Point, v: Point): Line {
  const pull = apart(a, b)
  return Array.from({ length: 13 }, (_, i) => {
    const t = i / 12
    const [h0, h1, h2, h3] = [2 * t ** 3 - 3 * t * t + 1, t ** 3 - 2 * t * t + t, 3 * t * t - 2 * t ** 3, t ** 3 - t * t]
    return [0, 1].map((k) => h0 * a[k] + h1 * pull * u[k] + h2 * b[k] - h3 * pull * v[k]) as unknown as Point
  })
}

/** The turn at `b` of the way from `a` to `c`, as a sine. */
function crossed(a: Point, b: Point, c: Point): number {
  return ((b[0] - a[0]) * (c[1] - b[1]) - (b[1] - a[1]) * (c[0] - b[0])) / (apart(a, b) * apart(b, c) || 1)
}

/** The width of the widest line, in pixels: around an end, the ink is at its full width within this. */
const WIDE = 40

/** A free end leans to a corner of its square end: it is made to go on straight, as far as a round thread fills it. */
function finished(line: Line, depthAt: (at: Point) => number): Line {
  const reach = Math.max(...line.slice(0, WIDE).map(depthAt))
  const most = lengthOf(line) * 0.45
  const straight = cutOf(line, Math.min(2.4 * reach, most), 3 * reach)
  const end = straight.line
  const bends = Math.abs(crossed(straight.at, end[Math.min(end.length - 1, Math.round(1.5 * reach))], end[Math.min(end.length - 1, Math.round(3 * reach))])) > 0.14
  // A bend is followed nearer to its end, which it would leave otherwise.
  const { line: rest, at, way } = bends ? cutOf(line, Math.min(1.4 * reach, most), 1.5 * reach) : straight
  const on = (far: number): Point => [at[0] + way[0] * far, at[1] + way[1] * far]
  let far = 0
  while (depthAt(on(far)) > 0) far += 0.5
  return [on(Math.max(0.5, far - reach)), ...rest]
}

/** Two ways this near to one straight line are one stroke of the pen. */
const STRAIGHT = -Math.cos((32 * Math.PI) / 180)

/** A line, its corners kept apart: smoothing stops at them. */
interface Stroke {
  line: Line
  corners: Point[]
}

function joined(branches: Branch[], meetings: Meeting[], depthAt: (at: Point) => number): Stroke[] {
  const lines = branches.map(({ line }) => line)
  const whole = lines.map(lengthOf)
  const cuts: Cut[][] = meetings.map(() => [])
  branches.forEach(({ ends }, branch) => {
    for (const end of [0, 1] as const) {
      const home = ends[end]
      if (home < 0) {
        const line = lines[branch]
        const ring = ends[1 - end] < 0 && apart(line[0], line[line.length - 1]) < 2
        if (!ring) lines[branch] = end ? finished([...line].reverse(), depthAt).reverse() : finished(line, depthAt)
        continue
      }
      const { reach } = meetings[home]
      const by = Math.min(1.25 * reach, whole[branch] * 0.4)
      const line = end ? [...lines[branch]].reverse() : lines[branch]
      const cut = cutOf(line, by, 1.6 * reach)
      lines[branch] = end ? cut.line.reverse() : cut.line
      cuts[home].push({ branch, end, at: cut.at, way: cut.way })
    }
  })

  /** What each end goes on with: more line, then perhaps another branch. */
  const after = new Map<string, { more: Line; to: Cut | null; corner?: Point }>()
  const key = ({ branch, end }: { branch: number; end: number }) => `${branch}:${end}`
  meetings.forEach(({ at, reach }, home) => {
    let left = cuts[home]
    const through: Line[] = []
    for (;;) {
      let best: [number, Cut, Cut] | null = null
      for (const a of left) for (const b of left) {
        if (a === b) continue
        const dot = a.way[0] * b.way[0] + a.way[1] * b.way[1]
        // Alone together, they are one line whatever they do, unless it is a corner.
        if (dot < STRAIGHT && (!best || dot < best[0])) best = [dot, a, b]
      }
      if (!best) break
      const [, a, b] = best
      const more = bridge(a.at, a.way, b.at, b.way)
      through.push(more)
      after.set(key(a), { more, to: b })
      after.set(key(b), { more: [...more].reverse(), to: a })
      left = left.filter((one) => one !== a && one !== b)
    }
    if (left.length === 0) return
    if (through.length === 0) {
      // They all meet at the point their own ways lead to, or as near to it as there is ink for a thread.
      let point = at
      const found = left.flatMap((a, i) => left.slice(i + 1).flatMap((b) => {
        const met = crossing(a.at, a.way, b.at, b.way)
        return met && met.along > -reach && met.other > -reach && apart(met.point, at) < 2.6 * reach ? [met.point] : []
      }))
      if (found.length) point = [found.reduce((s, [x]) => s + x, 0) / found.length, found.reduce((s, [, y]) => s + y, 0) / found.length]
      for (let i = 0; i < 40 && depthAt(point) < 0.62 * reach; i++) point = [point[0] + (at[0] - point[0]) * 0.08, point[1] + (at[1] - point[1]) * 0.08]
      const [a, b] = left
      if (left.length === 2) {
        after.set(key(a), { more: [a.at, point, b.at], to: b, corner: point })
        after.set(key(b), { more: [b.at, point, a.at], to: a, corner: point })
      } else for (const one of left) after.set(key(one), { more: [one.at, point], to: null, corner: point })
      return
    }
    for (const one of left) {
      // It goes on until it meets the line that passes.
      let end: Point | null = null
      let far = 3 * reach
      for (const line of through) for (let i = 1; i < line.length; i++) {
        const side: Point = [line[i][0] - line[i - 1][0], line[i][1] - line[i - 1][1]]
        const long = Math.hypot(...side) || 1
        const met = crossing(one.at, one.way, line[i - 1], [side[0] / long, side[1] / long])
        if (met && met.along > 0 && met.along < far && met.other >= -0.5 && met.other <= long + 0.5) {
          far = met.along
          end = met.point
        }
      }
      if (!end) end = through.flat().reduce((near, point) => (apart(point, one.at) < apart(near, one.at) ? point : near))
      after.set(key(one), { more: [one.at, end], to: null })
    }
  })

  const used = new Set<number>()
  const strokes: Stroke[] = []
  const walk = (start: number, from: 0 | 1) => {
    let line: Line = []
    const corners: Point[] = []
    let [branch, end]: [number, 0 | 1] = [start, from]
    for (;;) {
      if (used.has(branch)) break
      used.add(branch)
      line = line.concat(end ? [...lines[branch]].reverse() : lines[branch])
      const on = after.get(key({ branch, end: end ? 0 : 1 }))
      if (!on) break
      line = line.concat(on.more)
      if (on.corner) corners.push(on.corner)
      if (!on.to) break
      ;[branch, end] = [on.to.branch, on.to.end]
    }
    strokes.push({ line, corners })
  }
  // From the ends that go on to no other branch, then the loops.
  branches.forEach((_, branch) => {
    for (const end of [0, 1] as const) {
      const before = after.get(key({ branch, end }))
      if (used.has(branch) || before?.to) continue
      walk(branch, end)
      if (before) {
        const stroke = strokes[strokes.length - 1]
        stroke.line = [...[...before.more].reverse(), ...stroke.line]
        if (before.corner) stroke.corners.push(before.corner)
      }
    }
  })
  branches.forEach((_, branch) => !used.has(branch) && walk(branch, 0))
  return strokes
}

// ── A line a hand would draw ──

/** The same line with a point every `step`. */
function even(line: Line, step: number): Line {
  const long = lengthOf(line)
  const count = Math.max(1, Math.round(long / step))
  const out: Line = [line[0]]
  let [i, run] = [1, 0]
  for (let n = 1; n < count; n++) {
    const want = (n * long) / count
    while (i < line.length - 1 && run + apart(line[i - 1], line[i]) < want) run += apart(line[i - 1], line[i++])
    const side = apart(line[i - 1], line[i]) || 1
    const t = (want - run) / side
    out.push([line[i - 1][0] + (line[i][0] - line[i - 1][0]) * t, line[i - 1][1] + (line[i][1] - line[i - 1][1]) * t])
  }
  out.push(line[line.length - 1])
  return out
}

/** Takes the pixels' steps out. A closed line has no end to hold. */
function smoothed(line: Line, times: number, closed: boolean): Line {
  let now = closed ? line.slice(0, -1) : line
  const n = now.length
  if (n < 4) return line
  for (let t = 0; t < times; t++) {
    const old = now
    now = old.map((at, i) => {
      if (!closed && (i === 0 || i === n - 1)) return at
      const [a, b] = [old[(i + n - 1) % n], old[(i + 1) % n]]
      return [(a[0] + 2 * at[0] + b[0]) / 4, (a[1] + 2 * at[1] + b[1]) / 4]
    })
  }
  return closed ? [...now, now[0]] : now
}

/** The fewest of its points that stay within `off` of the line, corners always among them. */
export function fewest(line: Line, off: number): Line {
  const n = line.length
  const fits = (from: number, to: number) => {
    const [a, b] = [line[from], line[to]]
    const side = [b[0] - a[0], b[1] - a[1]]
    const long = side[0] ** 2 + side[1] ** 2 || 1e-9
    for (let i = from + 1; i < to; i++) {
      const t = Math.max(0, Math.min(1, ((line[i][0] - a[0]) * side[0] + (line[i][1] - a[1]) * side[1]) / long))
      if (Math.hypot(line[i][0] - a[0] - side[0] * t, line[i][1] - a[1] - side[1] * t) > off) return false
    }
    return true
  }
  // The fewest sides, and among those the most even: no lone long side beside a crowd of short ones.
  const cost = new Float64Array(n).fill(Infinity)
  const from = new Int32Array(n)
  cost[0] = 0
  for (let to = 1; to < n; to++) {
    for (let at = to - 1; at >= 0; at--) {
      const side = 1 + ((to - at) / n) ** 2 * 0.2
      if (cost[at] + side >= cost[to] || !fits(at, to)) continue
      cost[to] = cost[at] + side
      from[to] = at
    }
  }
  const kept: Line = []
  for (let at = n - 1; ; at = from[at]) {
    kept.unshift(line[at])
    if (at === 0) return kept
  }
}

/** Two corners this near are one, which the ink had blunted. */
function sharpened(line: Line, near: number): Line {
  const out = [...line]
  for (let i = 1; i + 2 < out.length; i++) {
    const [a, b, c, d] = out.slice(i - 1, i + 3)
    const [before, side, next] = [apart(a, b), apart(b, c), apart(c, d)]
    if (side > near || Math.min(before, next) < 2.5 * side) continue
    const u: Point = [(b[0] - a[0]) / before, (b[1] - a[1]) / before]
    const v: Point = [(c[0] - d[0]) / next, (c[1] - d[1]) / next]
    // Only where the line truly turns: a curve keeps its sides.
    if (u[0] * v[0] + u[1] * v[1] < -0.8) continue
    const met = crossing(b, u, c, v)
    if (met && met.along >= 0 && met.other >= 0 && met.along < 2 * near && met.other < 2 * near) out.splice(i, 2, met.point)
  }
  return out
}

export interface Hand {
  /** How far a side may run from the curve. */
  off: number
  /** Past this width a round spot is no dot. */
  dot: number
  /** The room between two points while a line is smoothed, and how many times it is. */
  step: number
  smooth: number
}

/** The centre lines of the ink, in its own pixels. A line of one point is a dot. */
export function traced(ink: Ink, { off, dot, step, smooth }: Hand): Line[] {
  return piecesOf(ink).flatMap((piece): Line[] => {
    const spot = dotOf(piece, dot)
    if (spot) return [[spot]]
    const depth = depths(piece)
    const depthAt = ([x, y]: Point) => depth[Math.floor(y) * piece.width + Math.floor(x)] ?? 0
    const thin = graphOf(worn(piece), piece.width, depth)
    const branches = withoutSpurs(thin.branches, thin.meetings, depthAt)
    if (branches.length === 0) return thin.meetings.slice(0, 1).map(({ at }) => [at])
    return joined(branches, thin.meetings, depthAt).map(({ line, corners }) => {
      const closed = apart(line[0], line[line.length - 1]) < 2 && lengthOf(line) > 20
      const rows: Line[] = [[]]
      for (const at of line) {
        rows[rows.length - 1].push(at)
        if (corners.includes(at) && rows[rows.length - 1].length > 1) rows.push([at])
      }
      const parts = rows.filter((row) => row.length > 1).map((row, _, all) => {
        const loop = closed && all.length === 1
        return sharpened(fewest(smoothed(even(row, step), smooth, loop), off), 7 * off)
      })
      return parts.reduce((all, part) => [...all, ...part.slice(1)])
    })
  })
}
