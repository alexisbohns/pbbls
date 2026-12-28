/** The browser half of `render-golden.ts`: draws every golden stone, then all of them on one sheet. */
import { CONCEPTS } from "../src/concepts"
import { stoneFor } from "../src/stone-for"
import { DRAWINGS, GOLDEN_INPUTS, TIED, type GoldenInput } from "./golden-set"
import { run, send } from "./page-kit"

/** Set by `render-golden.ts`. */
declare const GOLDEN_DENSITY: number
const DPR = GOLDEN_DENSITY
const COLUMNS = 10
const CELL = 220

run(async (renderer) => {
  const sheet = document.createElement("canvas")
  sheet.width = COLUMNS * CELL
  sheet.height = Math.ceil(GOLDEN_INPUTS.length / COLUMNS) * CELL
  const paper = sheet.getContext("2d")
  if (!paper) throw new Error("no 2D canvas")
  const canvas = document.createElement("canvas")
  const picture = async (name: string, { sign, night, ...input }: GoldenInput) => {
    const { material, spec, view } = stoneFor({ ...input, strokes: sign === null ? null : DRAWINGS[sign] })
    renderer.draw(canvas, CONCEPTS[material], spec, { ...view, dpr: DPR, night })
    await send(`${name}-${material}-${sign ?? "plain"}-${view.px}.png`, canvas)
  }
  for (const [i, input] of GOLDEN_INPUTS.entries()) {
    await picture(String(i).padStart(2, "0"), input)
    const x = (i % COLUMNS) * CELL
    const y = Math.floor(i / COLUMNS) * CELL
    paper.fillStyle = input.night ? "#121212" : "#F2EEE4"
    paper.fillRect(x, y, CELL, CELL)
    const scale = Math.min(1, CELL / canvas.width)
    const side = canvas.width * scale
    const tall = canvas.height * scale
    paper.drawImage(canvas, x + (CELL - side) / 2, y + (CELL - tall) / 2, side, tall)
  }
  await send("sheet.png", sheet)
  await picture("tied", TIED)
})
