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
/** A pair farther apart than its need and this is left out of the list of pairs to compare. */
const REACH = 32
/** How hard a stone is drawn back to its day at the first turn; it fades to nothing. */
const PULL = 0.03

interface Stone {
  x: number
  y: number
  width: number
  seatX: number
  seatY: number
  /** Where it was when the list of pairs was last made. */
  listedX: number
  listedY: number
}

interface Pair {
  a: Stone
  b: Stone
  /** How far apart their centres must be. */
  need: number
  /** Its place among all the pairs. */
  rank: number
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
    return { x, y, width: WIDTHS[intensity] * shrink, seatX: x, seatY: y, listedX: x, listedY: y }
  })
}

/** Every pair, in the order they are pushed apart: the places depend on it. */
function pairsOf(stones: readonly Stone[]): Pair[] {
  const pairs: Pair[] = []
  stones.forEach((a, i) => {
    for (const b of stones.slice(0, i)) pairs.push({ a, b, need: a.width / 2 + b.width / 2 + CLEARANCE, rank: pairs.length })
  })
  return pairs
}

/**
 * The pairs that can touch before either stone has strayed, in the same order.
 * A pair left out is more than `need + REACH` apart, and two stones that have
 * each moved less than `REACH / 2` are still more than `need` apart.
 */
function listNear(stones: readonly Stone[], all: readonly Pair[]): Pair[] {
  for (const stone of stones) {
    stone.listedX = stone.x
    stone.listedY = stone.y
  }
  // A plain loop: a crowded month lists on almost every turn, and `filter` is slower without a compiler.
  const near: Pair[] = []
  for (let i = 0; i < all.length; i++) {
    const { a, b, need } = all[i]
    const dx = a.x - b.x
    const dy = a.y - b.y
    if (dx * dx + dy * dy <= (need + REACH) * (need + REACH)) near.push(all[i])
  }
  return near
}

/** Whether a stone has gone so far that a pair left out of the list could now touch. */
function strayed(stone: Stone): boolean {
  const dx = stone.x - stone.listedX
  const dy = stone.y - stone.listedY
  return dx * dx + dy * dy >= (REACH / 2) ** 2
}

/** Pushes the two apart when they are closer than they need to be, and says whether it did. */
function pushApart({ a, b, need }: Pair): boolean {
  const dx = a.x - b.x
  const dy = a.y - b.y
  // Most pairs are far apart, and this is much cheaper than `hypot` without a compiler.
  if (dx * dx + dy * dy > need * need * 1.000001) return false
  const distance = Math.hypot(dx, dy) || 1
  if (distance >= need) return false
  const share = (need - distance) / 2 / distance
  a.x += dx * share
  a.y += dy * share
  b.x -= dx * share
  b.y -= dy * share
  return true
}

/**
 * Pushes apart every touching pair, in order. `near` is enough until a stone
 * strays, which can happen halfway: the pairs after that one are then read from
 * `all`. Says whether `near` still holds.
 */
function pushAll(near: readonly Pair[], all: readonly Pair[]): boolean {
  let pairs = near
  let holds = true
  for (let i = 0; i < pairs.length; i++) {
    const pair = pairs[i]
    if (!pushApart(pair) || !holds || !(strayed(pair.a) || strayed(pair.b))) continue
    holds = false
    pairs = all
    i = pair.rank
  }
  return holds
}

function keepInRing(stone: Stone): void {
  const dx = stone.x - CENTRE
  const dy = stone.y - CENTRE
  const distance = Math.hypot(dx, dy)
  const kept = Math.min(OUTER - stone.width / 2, Math.max(INNER + stone.width / 2, distance))
  stone.x = CENTRE + (dx / distance) * kept
  stone.y = CENTRE + (dy / distance) * kept
}

/**
 * The centre and width of each pebble's stone, in points in a 361 square, in the
 * order given. The places are those of comparing every pair on every turn, to
 * the last digit: a crowded month turns any difference into points.
 */
export function ringOf(pebbles: readonly RingPebble[]): { x: number; y: number; width: number }[] {
  const stones = seated(pebbles)
  const all = pairsOf(stones)
  let near: Pair[] | null = null
  for (let turn = 0; turn < TURNS; turn++) {
    const fade = 1 - turn / TURNS
    for (const stone of stones) {
      stone.x += (stone.seatX - stone.x) * PULL * fade
      stone.y += (stone.seatY - stone.y) * PULL * fade
    }
    if (near === null || stones.some(strayed)) near = listNear(stones, all)
    if (!pushAll(near, all)) near = null
    for (const stone of stones) keepInRing(stone)
  }
  return stones.map(({ x, y, width }) => ({ x, y, width }))
}
