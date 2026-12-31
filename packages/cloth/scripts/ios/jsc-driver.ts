/**
 * Calls the generated `cloth.js` as Swift will, in the JavaScriptCore shell, and
 * holds its ring to the golden one. See `check-jsc.ts`.
 */
import golden from "../../golden/ring.json"
import type * as Entry from "./entry"
import { TIMED } from "./pieces"

declare const print: (line: string) => void
declare const clothPlan: typeof Entry.clothPlan
declare const clothUniforms: typeof Entry.clothUniforms
declare const clothThread: typeof Entry.clothThread
declare const clothOutline: typeof Entry.clothOutline
declare const clothRing: typeof Entry.clothRing
declare const clothRow: typeof Entry.clothRow
declare const clothTongues: typeof Entry.clothTongues
declare const clothFlat: typeof Entry.clothFlat
declare const clothNameWidth: typeof Entry.clothNameWidth

/** Milliseconds a plan may take here. The phone takes about twice the Mac's time, and has 100 for the whole picture. */
const BUDGET = 40
/** A plan is timed this many times and keeps its best: the others say how busy the machine was. */
const RUNS = 5

const best = (work: () => void) =>
  Math.min(
    ...Array.from({ length: RUNS }, () => {
      const start = Date.now()
      work()
      return Date.now() - start
    }),
  )

const wrong: string[] = []
const rings = golden.map(({ name, pebbles, places }) => {
  const asked = JSON.stringify(pebbles)
  let ring: ReturnType<typeof clothRing> = []
  const ms = best(() => (ring = clothRing(asked)))
  if (ring.length !== places.length) wrong.push(`${name}: ${places.length} stones became ${ring.length}`)
  ring.forEach((at, i) => {
    const off = Math.max(Math.abs(at.x - places[i]?.x), Math.abs(at.y - places[i]?.y), Math.abs(at.width - places[i]?.width))
    if (!(off <= 0.05)) wrong.push(`${name}: stone ${i} is ${off.toFixed(2)} from its golden place`)
  })
  return `${name} ${ms}`
})
print(`cloth.js: a ring, in ms: ${rings.join(", ")}`)

const times = TIMED.map(([name, piece, night]) => {
  const job = JSON.stringify({ piece, density: 3, night })
  const planned = best(() => void clothPlan(job))
  const handed = best(() => {
    const { columns } = clothPlan(job)
    columns.forEach((_, i) => clothUniforms(i))
    clothThread()
    clothOutline()
    clothFlat(JSON.stringify(piece), night)
  })
  return { name, planned, handed }
})
clothRow(JSON.stringify({ widths: [40], side: 54, gap: 26, end: 26, viewport: 393 }))
clothTongues()
if (!clothNameWidth("Zoé", 17) || clothNameWidth("李", 17) !== null) wrong.push("clothNameWidth: a name has no width, or a missing sign has one")

print(`cloth.js: a plan, in ms: ${times.map(({ name, planned }) => `${name} ${planned}`).join(", ")}`)
print(`cloth.js: a plan with its bytes and flat cloth, at most ${Math.max(...times.map(({ handed }) => handed))} ms`)
for (const { name, planned } of times.filter((time) => time.planned > BUDGET)) print(`${name} takes ${planned} ms, over the budget of ${BUDGET} ms`)
for (const line of wrong.slice(0, 40)) print(line)
print(wrong.length ? `${wrong.length} differences` : `${golden.length} rings and ${times.length} plans pass`)
