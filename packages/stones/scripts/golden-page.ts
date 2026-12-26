/** The browser half of `render-golden.ts`: draws every golden stone, then all of them on one sheet. */
import { CONCEPTS } from "../src/concepts"
import { loadStoneFields } from "../src/fields"
import { StoneRenderer } from "../src/renderer"
import { stoneFor } from "../src/stone-for"
import { DRAWINGS, GOLDEN_INPUTS } from "./golden-set"

const DPR = 2
const COLUMNS = 10
const CELL = 220

async function send(name: string, canvas: HTMLCanvasElement): Promise<void> {
  const picture = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"))
  if (!picture) throw new Error(`no picture for ${name}`)
  await fetch(`/picture?file=${encodeURIComponent(name)}`, { method: "POST", body: picture })
}

async function draw(): Promise<void> {
  if (!(await loadStoneFields())) throw new Error("the fields did not load")
  const renderer = StoneRenderer.create({ maxBakes: 2 })
  if (!renderer) throw new Error("no WebGL2")
  const sheet = document.createElement("canvas")
  sheet.width = COLUMNS * CELL
  sheet.height = Math.ceil(GOLDEN_INPUTS.length / COLUMNS) * CELL
  const paper = sheet.getContext("2d")
  if (!paper) throw new Error("no 2D canvas")
  const canvas = document.createElement("canvas")
  for (const [i, { sign, night, ...input }] of GOLDEN_INPUTS.entries()) {
    const { material, spec, view } = stoneFor({ ...input, strokes: sign === null ? null : DRAWINGS[sign] })
    renderer.draw(canvas, CONCEPTS[material], spec, { ...view, dpr: DPR, night })
    await send(`${String(i).padStart(2, "0")}-${material}-${sign ?? "plain"}-${view.px}.png`, canvas)
    const x = (i % COLUMNS) * CELL
    const y = Math.floor(i / COLUMNS) * CELL
    paper.fillStyle = night ? "#121212" : "#F2EEE4"
    paper.fillRect(x, y, CELL, CELL)
    const scale = Math.min(1, CELL / canvas.width)
    const side = canvas.width * scale
    const tall = canvas.height * scale
    paper.drawImage(canvas, x + (CELL - side) / 2, y + (CELL - tall) / 2, side, tall)
  }
  await send("sheet.png", sheet)
}

draw().then(
  () => fetch("/done", { method: "POST" }),
  (error: unknown) => fetch(`/fail?why=${encodeURIComponent(String(error))}`, { method: "POST" }),
)
