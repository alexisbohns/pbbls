/** Where the month's stones sit around the cover: day 1 at the foot, then clockwise. */
import type { RingPebble } from "./types"

const CENTRE = 361 / 2
const RADIUS = 131
const INNER = 90
const OUTER = 168
/** How far past one turn of the ring the stones may add up to before they all shrink. */
const SLACK = 1.35
const WIDTHS = { 1: 22, 2: 32, 3: 46 } as const
const SIZE = 0.87
const PLACES = 32
/** Between the pebbles of one day: along the ring in days, and in or out of it in points. */
const DAY_SPREAD = 0.5
const DAY_OFFSET = 9
const CLEARANCE = 5

const TURNS = 1500
/** After these, only the pairs close enough to touch are compared, which gives the same places far sooner. */
const EXHAUSTIVE_TURNS = 200
const RELIST_EVERY = 50
const REACH = 8
/** How hard a stone is drawn back to its day at the first turn; it fades to nothing. */
const PULL = 0.03

interface Stone {
  x: number
  y: number
  width: number
  seatX: number
  seatY: number
}

interface Pair {
  a: Stone
  b: Stone
  /** How far apart their centres must be. */
  need: number
}

/** The stones before they make room for one another, each on its day. */
function seated(pebbles: readonly RingPebble[]): Stone[] {
  const raw = pebbles.reduce((sum, p) => sum + WIDTHS[p.intensity], 0)
  const shrink = SIZE * Math.min(1, Math.sqrt((2 * Math.PI * RADIUS * SLACK) / raw))
  const ofDay = new Map<number, number>()
  for (const { day } of pebbles) ofDay.set(day, (ofDay.get(day) ?? 0) + 1)
  const before = new Map<number, number>()
  return pebbles.map(({ day, intensity }) => {
    const count = ofDay.get(day) ?? 1
    const rank = before.get(day) ?? 0
    before.set(day, rank + 1)
    const angle = Math.PI / 2 + ((day + (rank - (count - 1) / 2) * DAY_SPREAD) / PLACES) * 2 * Math.PI
    const orbit = RADIUS + (count > 1 ? (rank % 2 ? DAY_OFFSET : -DAY_OFFSET) : 0)
    const x = CENTRE + orbit * Math.cos(angle)
    const y = CENTRE + orbit * Math.sin(angle)
    return { x, y, width: WIDTHS[intensity] * shrink, seatX: x, seatY: y }
  })
}

/** Every pair, in the order they are pushed apart: the places depend on it. */
function pairsOf(stones: readonly Stone[]): Pair[] {
  return stones.flatMap((a, i) => stones.slice(0, i).map((b) => ({ a, b, need: a.width / 2 + b.width / 2 + CLEARANCE })))
}

function pushApart({ a, b, need }: Pair): void {
  const dx = a.x - b.x
  const dy = a.y - b.y
  const distance = Math.hypot(dx, dy) || 1
  if (distance >= need) return
  const share = (need - distance) / 2 / distance
  a.x += dx * share
  a.y += dy * share
  b.x -= dx * share
  b.y -= dy * share
}

function keepInRing(stone: Stone): void {
  const dx = stone.x - CENTRE
  const dy = stone.y - CENTRE
  const distance = Math.hypot(dx, dy)
  const kept = Math.min(OUTER - stone.width / 2, Math.max(INNER + stone.width / 2, distance))
  stone.x = CENTRE + (dx / distance) * kept
  stone.y = CENTRE + (dy / distance) * kept
}

/** The centre and width of each pebble's stone, in points in a 361 square, in the order given. */
export function ringOf(pebbles: readonly RingPebble[]): { x: number; y: number; width: number }[] {
  const stones = seated(pebbles)
  const all = pairsOf(stones)
  let near = all
  for (let turn = 0; turn < TURNS; turn++) {
    if (turn >= EXHAUSTIVE_TURNS && turn % RELIST_EVERY === 0) {
      near = all.filter(({ a, b, need }) => Math.hypot(a.x - b.x, a.y - b.y) < need + REACH)
    }
    const fade = 1 - turn / TURNS
    for (const stone of stones) {
      stone.x += (stone.seatX - stone.x) * PULL * fade
      stone.y += (stone.seatY - stone.y) * PULL * fade
    }
    for (const pair of near) pushApart(pair)
    for (const stone of stones) keepInRing(stone)
  }
  return stones.map(({ x, y, width }) => ({ x, y, width }))
}
