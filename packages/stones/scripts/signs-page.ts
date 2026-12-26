/** The browser half of `render-golden.ts … signs`: the eighteen domains on the nine materials, large and as in a list. */
import signs from "../golden/signs.json"
import { CONCEPTS } from "../src/concepts"
import type { StoneRenderer } from "../src/renderer"
import { signFrom } from "../src/sign"
import type { Emotion, MaterialId, Polarity } from "../src/types"
import { run, send } from "./page-kit"

const DPR = 2
const LABEL = 80 * DPR
const TOP = 16 * DPR
const COLUMNS: ReadonlyArray<readonly [MaterialId, Polarity, Emotion[]]> = [
  ["starry-opal", "highlight", ["joy"]],
  ["onyx", "highlight", ["joy", "sadness"]],
  ["malachite", "highlight", ["sadness"]],
  ["veined-pebble", "neutral", ["peace"]],
  ["nicolo", "neutral", ["pride", "fear"]],
  ["night-opal", "lowlight", ["peace"]],
  ["mended-basalt", "lowlight", ["sadness", "joy"]],
  ["labradorite", "lowlight", ["fear"]],
  ["hot-crack", "lowlight", ["anger"]],
]

async function sheet(renderer: StoneRenderer, px: 44 | 88): Promise<void> {
  const cell = Math.round(px * 1.3 * DPR)
  const rows = Object.entries(signs)
  const canvas = document.createElement("canvas")
  canvas.width = LABEL + cell * COLUMNS.length
  canvas.height = TOP + cell * rows.length
  const paper = canvas.getContext("2d")
  if (!paper) throw new Error("no 2D canvas")
  paper.fillStyle = "#F2EEE4"
  paper.fillRect(0, 0, canvas.width, canvas.height)
  paper.fillStyle = "#333"
  paper.font = `${(px === 44 ? 7 : 9) * DPR}px sans-serif`
  COLUMNS.forEach(([material], i) => paper.fillText(material, LABEL + i * cell + 4, 11 * DPR))
  const stone = document.createElement("canvas")
  rows.forEach(([name, paths], j) => {
    paper.fillText(name, 4, TOP + (j + 0.5) * cell)
    const glyph = signFrom(paths.map((d) => ({ d, width: 6 })))
    COLUMNS.forEach(([material, polarity, emotions], i) => {
      const spec = { polarity, size: "large" as const, emotions, glyph, seed: 1000 + j * 977 + i * 131 }
      renderer.draw(stone, CONCEPTS[material], spec, { px, dpr: DPR })
      paper.drawImage(stone, LABEL + (i + 0.5) * cell - stone.width / 2, TOP + (j + 0.5) * cell - stone.height / 2)
    })
  })
  await send(`signs-${px}.png`, canvas)
}

run(async (renderer) => {
  await sheet(renderer, 88)
  await sheet(renderer, 44)
})
