/** The browser half of `render-golden.ts … births`: each pair of a stone and a birth, from contact to rest. */
import type { StoneRenderer } from "../src/renderer"
import { revealOf, revealView } from "../src/reveal"
import { birthOf, clockOf, instantOf, type BirthClock } from "../src/reveal-birth"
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

run(async (renderer) => {
  await sheet(renderer, "light")
  await sheet(renderer, "dark")
})
