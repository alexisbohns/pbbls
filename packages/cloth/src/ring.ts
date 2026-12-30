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
/** How hard a stone is drawn back to its day at the first turn; it fades to nothing. */
const PULL = 0.03

/**
 * A pair is listed when it is at most this much farther apart than it needs to
 * be. A narrow list is short, but soon out of date while the stones still travel:
 * one that lasts fewer than `SHORT_LIVED` turns is followed by one twice as wide,
 * and a wide one gives way to a narrow one once it has lasted `LONG_LIVED`.
 */
const NARROW = 8
const WIDE = 128
const SHORT_LIVED = 20
const LONG_LIVED = 60

interface Stone {
  x: number
  y: number
  width: number
  half: number
  seatX: number
  seatY: number
  /** Its place among the stones. */
  rank: number
  /** Where it was when the pairs were last listed. */
  listedX: number
  listedY: number
  /** Where its own neighbours end in the list. They begin where those of the stone before it end. */
  end: number
}

/**
 * The pairs that can touch before any stone has strayed, each a stone and one
 * of the stones before it, in the order they are pushed apart.
 */
interface Near {
  /** The earlier stone of each pair. */
  others: Stone[]
  /** How far apart the centres of each pair must be. */
  needs: number[]
  reach: number
  /** The square of how far a stone may go before a pair left out could touch. */
  astray: number
  /** The turn it was made at. */
  since: number
}

/** The stones before they make room for one another, each on its day. */
function seated(pebbles: readonly RingPebble[]): Stone[] {
  const raw = pebbles.reduce((sum, p) => sum + WIDTHS[p.intensity], 0)
  const shrink = SIZE * Math.min(1, Math.sqrt((2 * Math.PI * RADIUS * SLACK) / raw))
  const ofDay = new Map<number, number>()
  for (const { day } of pebbles) ofDay.set(day, (ofDay.get(day) ?? 0) + 1)
  const before = new Map<number, number>()
  return pebbles.map(({ day, intensity }, i) => {
    const count = ofDay.get(day) ?? 1
    const rank = before.get(day) ?? 0
    before.set(day, rank + 1)
    const angle = Math.PI / 2 + ((day + (rank - (count - 1) / 2) * DAY_SPREAD) / PLACES) * 2 * Math.PI
    const orbit = RADIUS + (count > 1 ? (rank % 2 ? DAY_OFFSET : -DAY_OFFSET) : 0)
    const x = CENTRE + orbit * Math.cos(angle)
    const y = CENTRE + orbit * Math.sin(angle)
    const width = WIDTHS[intensity] * shrink
    return { x, y, width, half: width / 2, seatX: x, seatY: y, rank: i, listedX: x, listedY: y, end: 0 }
  })
}

/**
 * Lists the pairs from where the stones now are. A pair left out is more than
 * `need + reach` apart, and two stones that have each moved less than
 * `reach / 2` are still more than `need` apart: any reach gives the same places.
 */
function list(stones: readonly Stone[], near: Near, turn: number): void {
  const { others, needs } = near
  const reach = turn - near.since < SHORT_LIVED ? Math.min(near.reach * 2, WIDE) : NARROW
  near.reach = reach
  near.astray = (reach / 2) ** 2
  near.since = turn
  let count = 0
  for (const stone of stones) {
    const { x, y, half, rank } = stone
    stone.listedX = x
    stone.listedY = y
    for (let i = 0; i < rank; i++) {
      const other = stones[i]
      const dx = x - other.x
      const dy = y - other.y
      const need = half + other.half + CLEARANCE
      if (dx * dx + dy * dy > (need + reach) * (need + reach)) continue
      others[count] = other
      needs[count] = need
      count++
    }
    stone.end = count
  }
}

/** The place in the list of the last pair of `stone` that comes no later than its pair with `other`. */
function lastOf(stones: readonly Stone[], near: Near, stone: Stone, other: Stone): number {
  let next = stone.rank > 0 ? stones[stone.rank - 1].end : 0
  while (next < stone.end && near.others[next].rank <= other.rank) next++
  return next - 1
}

/**
 * Pushes apart every pair closer than it needs to be, in order: the places
 * depend on it. When a stone strays halfway, the pairs still to come are listed
 * again.
 */
function pushAll(stones: readonly Stone[], near: Near, turn: number): void {
  // Local names throughout: without a compiler, reading a property costs as much as the sums do.
  const { others, needs } = near
  const { hypot } = Math
  let { astray } = near
  let at = 0
  for (const stone of stones) {
    let { x, y, listedX, listedY, end } = stone
    if (at === end) continue
    for (; at < end; at++) {
      const other = others[at]
      const need = needs[at]
      const otherX = other.x
      const otherY = other.y
      const dx = x - otherX
      const dy = y - otherY
      // A pair listed is often not touching, and this is cheaper than `hypot`.
      if (dx * dx + dy * dy > need * need * 1.000001) continue
      const distance = hypot(dx, dy) || 1
      if (distance >= need) continue
      const share = (need - distance) / 2 / distance
      const pushX = dx * share
      const pushY = dy * share
      x += pushX
      y += pushY
      const pushedX = otherX - pushX
      const pushedY = otherY - pushY
      other.x = pushedX
      other.y = pushedY

      const strayX = x - listedX
      const strayY = y - listedY
      const otherStrayX = pushedX - other.listedX
      const otherStrayY = pushedY - other.listedY
      if (strayX * strayX + strayY * strayY < astray && otherStrayX * otherStrayX + otherStrayY * otherStrayY < astray) continue
      stone.x = x
      stone.y = y
      list(stones, near, turn)
      ;({ astray } = near)
      ;({ listedX, listedY, end } = stone)
      at = lastOf(stones, near, stone, other)
    }
    stone.x = x
    stone.y = y
  }
}

/** Brings every stone back between the two edges of the ring, then draws it towards its day. Says whether one has strayed. */
function settle(stones: readonly Stone[], pull: number, astray: number): boolean {
  const { hypot } = Math
  let strayed = false
  for (const stone of stones) {
    const { half, seatX, seatY } = stone
    const dx = stone.x - CENTRE
    const dy = stone.y - CENTRE
    const distance = hypot(dx, dy)
    const nearest = INNER + half
    const farthest = OUTER - half
    const kept = distance < nearest ? nearest : distance > farthest ? farthest : distance
    let x = CENTRE + (dx / distance) * kept
    let y = CENTRE + (dy / distance) * kept
    // Not `PULL * pull` worked out once: that rounds otherwise.
    x += (seatX - x) * PULL * pull
    y += (seatY - y) * PULL * pull
    stone.x = x
    stone.y = y
    const strayX = x - stone.listedX
    const strayY = y - stone.listedY
    if (strayX * strayX + strayY * strayY >= astray) strayed = true
  }
  return strayed
}

/**
 * The centre and width of each pebble's stone, in points in a 361 square, in the
 * order given. The places are those of comparing every pair on every turn, to
 * the last digit: a crowded month turns any difference into points. So a sum
 * here may be saved, but never written another way.
 */
export function ringOf(pebbles: readonly RingPebble[]): { x: number; y: number; width: number }[] {
  const stones = seated(pebbles)
  // As if a list had long been made, so that the first is a narrow one.
  const near: Near = { others: [], needs: [], reach: NARROW, astray: 0, since: -SHORT_LIVED }
  list(stones, near, 0)
  for (let turn = 0; turn < TURNS; turn++) {
    pushAll(stones, near, turn)
    // The pull is the next turn's: every stone starts on its seat, and after the last turn nothing is left of it.
    const strayed = settle(stones, 1 - (turn + 1) / TURNS, near.astray)
    if (strayed || (near.reach > NARROW && turn - near.since >= LONG_LIVED)) list(stones, near, turn)
  }
  return stones.map(({ x, y, width }) => ({ x, y, width }))
}
