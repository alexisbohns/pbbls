/**
 * The browser half of `render-golden.ts … births`: each pair of a stone and a birth, from contact to rest, on a sheet for
 * each theme. Then five images of each pair, one a file, as a phone draws them: `compare:pictures` reads those.
 */
import type { StoneRenderer } from "../src/renderer"
import { revealOf, revealView } from "../src/reveal"
import { birthOf, clockOf, instantOf, type BirthClock } from "../src/reveal-birth"
import { supersampleOf } from "../src/stone-frame"
import { stoneFor } from "../src/stone-for"
import { GOLDEN_BIRTHS, strokesOf } from "./golden-births"
import { run, send } from "./page-kit"

const PX = 150
const CELL = 190
const LABEL = 130
const PAPER = { light: ["#ffffff", "#222222"], dark: ["#12080a", "#dddddd"] } as const

/** Contact, the wait or the crack, five moments of the cut, the breath, the nod, the end. */
function moments({ begins, closes, ends }: BirthClock): number[] {
  const cut = closes - begins
  const after = ends - closes
  return [0, begins * 0.4, begins * 0.7, begins + cut * 0.1, begins + cut * 0.3, begins + cut * 0.6, closes, closes + after * 0.3, closes + after * 0.45, closes + after * 0.7, closes + after * 0.9, ends]
}

async function sheet(renderer: StoneRenderer, theme: keyof typeof PAPER): Promise<void> {
  const [paper, ink] = PAPER[theme]
  const canvas = document.createElement("canvas")
  canvas.width = LABEL + CELL * 12
  canvas.height = CELL * GOLDEN_BIRTHS.length
  const page = canvas.getContext("2d")
  if (!page) throw new Error("no 2D canvas")
  page.fillStyle = paper
  page.fillRect(0, 0, canvas.width, canvas.height)
  page.fillStyle = ink
  page.font = "13px sans-serif"
  const stone = document.createElement("canvas")
  GOLDEN_BIRTHS.forEach(({ sign, ...inputs }, row) => {
    const { id, material, film } = birthOf(inputs)
    const { spec } = stoneFor({ ...inputs, strokes: strokesOf(sign), pebbleId: `birth-${row}`, displayed: PX })
    if (typeof spec.glyph === "string") throw new Error("a drawing was expected")
    const reveal = revealOf(material, id)
    const clock = clockOf(film.course, spec.glyph)
    ;[material, id, sign ?? "no sign", `${clock.ends.toFixed(1)} s`].forEach((text, i) => page.fillText(text, 6, row * CELL + 40 + i * 20))
    moments(clock).forEach((seconds, column) => {
      const view = revealView(reveal, { px: 240, displayed: PX, dpr: 1, night: theme === "dark" }, instantOf(film.course, clock, seconds), clock.soft)
      if (!renderer.draw(stone, reveal, spec, view)) throw new Error("the context was lost")
      const x = LABEL + column * CELL
      page.save()
      page.beginPath()
      page.rect(x, row * CELL, CELL, CELL)
      page.clip()
      page.drawImage(stone, x + (CELL - stone.width) / 2, row * CELL + (CELL - stone.height) / 2)
      page.restore()
    })
  })
  await send(`births-${theme}.png`, canvas)
}

/** Set by `render-golden.ts`. */
declare const GOLDEN_DENSITY: number

/** The golden births' first rows: one of each pair. */
const PAIRS = 23
const SHOWN = 96

/** The bench of each phone draws the same, under the same names. */
async function singles(renderer: StoneRenderer): Promise<void> {
  const stone = document.createElement("canvas")
  for (const [row, { sign, ...inputs }] of GOLDEN_BIRTHS.slice(0, PAIRS).entries()) {
    const { id, material, film } = birthOf(inputs)
    const { spec, view } = stoneFor({ ...inputs, strokes: strokesOf(sign), pebbleId: "3f2504e0-4f89-41d3-9a0c-0305e82c3301", displayed: SHOWN })
    if (typeof spec.glyph === "string") throw new Error("a drawing was expected")
    const reveal = revealOf(material, id)
    const clock = clockOf(film.course, spec.glyph)
    const { begins, closes, ends } = clock
    const after = ends - closes
    for (const [i, seconds] of [begins * 0.7, (begins + closes) / 2, closes + after * 0.45, closes + after * 0.9, ends].entries()) {
      const size = { ...view, dpr: GOLDEN_DENSITY, night: false, supersample: supersampleOf(view.px) }
      if (!renderer.draw(stone, reveal, spec, revealView(reveal, size, instantOf(film.course, clock, seconds), clock.soft))) throw new Error("the context was lost")
      await send(`${String(row).padStart(2, "0")}-${material}-${id}-${i}.png`, stone)
    }
  }
}

run(async (renderer) => {
  await singles(renderer)
  await sheet(renderer, "light")
  await sheet(renderer, "dark")
})
