/**
 * Calls the generated `layout.js` as Swift will, in the JavaScriptCore shell, and
 * holds the packed numbers to the golden ones. See `check-golden-jsc.ts`.
 */
import golden from "../../golden/stones.json"
import { DRAWINGS, GOLDEN_INPUTS } from "../golden-set"
import type * as Entry from "./entry"
import { offsetOf, STRUCT_BYTES } from "./pack"

declare const readFile: (path: string, mode: "binary") => Uint8Array
declare const print: (line: string) => void
/** Milliseconds, set by the caller. */
declare const BUDGET: number
declare const stonesOpen: typeof Entry.stonesOpen
declare const stonesPlan: typeof Entry.stonesPlan
declare const stonesPass: typeof Entry.stonesPass
declare const stonesField: typeof Entry.stonesField
declare const stonesSign: typeof Entry.stonesSign
declare const stonesOutline: typeof Entry.stonesOutline

const PASSES = ["sign", "matter", "right", "left", "up", "down", "geometry", "light"] as const

stonesOpen(new Uint8Array(readFile("fields.bin", "binary")).buffer)

const wrong: string[] = []
const times = GOLDEN_INPUTS.map(({ sign, night, ...inputs }, i) => {
  const given = { ...inputs, strokes: sign === null ? null : DRAWINGS[sign] }
  const job = JSON.stringify({ inputs: given, density: 3, night })
  let start = Date.now()
  const plan = stonesPlan(job)
  const planned = Date.now() - start
  start = Date.now()
  const passes = PASSES.map((name) => stonesPass(name))
  stonesField(plan.outline)
  if (plan.sign) stonesSign(plan.sign)
  stonesOutline(JSON.stringify(given))
  const handed = Date.now() - start

  const want = golden.stones[i].expect
  const view = new DataView(passes[1])
  const numbers: Array<[string, number[]]> = [["uSeed", [want.uSeed]], ["uGs", [want.uGs]], ["uGbox", want.uGbox], ["uData", want.data.flat()]]
  for (const [name, values] of numbers) {
    values.forEach((value, k) => {
      const found = view.getFloat32(offsetOf(name) + k * 4, true)
      if (!(Math.abs(found - Math.fround(value)) <= golden.tolerance)) wrong.push(`stone ${i} ${name}[${k}]: ${value} became ${found}`)
    })
  }
  if (plan.material !== want.material) wrong.push(`stone ${i}: ${want.material} became ${plan.material}`)
  if (passes.some((bytes) => bytes.byteLength !== STRUCT_BYTES)) wrong.push(`stone ${i}: a pass of the wrong length`)
  return { planned, handed, what: `stone ${i} (${plan.material} ${sign})` }
}).sort((a, b) => b.planned - a.planned)

const mean = (of: "planned" | "handed") => (times.reduce((sum, time) => sum + time[of], 0) / times.length).toFixed(0)
print(`layout.js: a plan in ${mean("planned")} ms on average, at most ${times.slice(0, 4).map(({ planned, what }) => `${planned} (${what})`).join(", ")}; then its passes, field and sign in ${mean("handed")} ms`)
for (const { planned, what } of times.filter((time) => time.planned > BUDGET)) print(`${what} takes ${planned} ms, over the budget of ${BUDGET} ms`)
for (const line of wrong.slice(0, 40)) print(line)
print(wrong.length ? `${wrong.length} differences` : `${times.length} plans agree`)
