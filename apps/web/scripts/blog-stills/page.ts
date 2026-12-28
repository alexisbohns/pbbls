/**
 * The browser half of `render-blog-stills.ts`: draws every still of the manifest
 * and the link preview, and posts each back as a PNG.
 */
import { drawRefused } from "atelier:refused"
import { specOf } from "@/lib/blog/exhibitions/still-files"
import { WHAT_A_DAY_STILLS } from "@/lib/blog/exhibitions/what-a-day-stills"
import type { ExhibitStone, Still } from "@/lib/blog/exhibitions/types"
import { whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"
import { CONCEPTS, loadStoneFields, starryOpalStages, StoneRenderer } from "@/lib/blog/exhibitions/first-look"
import { COVER_STONES, PAPER } from "./cover"

const post = async (file: string, canvas: HTMLCanvasElement) => {
  const response = await fetch(`/picture?file=${encodeURIComponent(file)}`, {
    method: "POST",
    body: canvas.toDataURL("image/png"),
  })
  if (!response.ok) throw new Error(`could not save ${file}`)
}

/** As the page's engine samples them, so the still and the live stone share a grain. */
const supersample = (px: number, close: boolean) => (px < 130 ? 2 : close ? 1.1 : 1.25)

function draw(renderer: StoneRenderer, canvas: HTMLCanvasElement, stone: ExhibitStone, still: Pick<Still, "px" | "crop" | "stage">) {
  const { material, spec } = specOf(stone)
  const { px, crop, stage } = still
  const view = { px, crop, dpr: 2, extent: 1.5, supersample: supersample(px, Boolean(crop)) }
  const drawn =
    stage === undefined
      ? renderer.draw(canvas, CONCEPTS[material], spec, view)
      : renderer.draw(canvas, starryOpalStages, spec, { ...view, params: { uStage: stage } })
  if (!drawn) throw new Error("the drawing context was lost")
}

/** Stones on the blog's paper, no words. */
async function cover(renderer: StoneRenderer) {
  const { file, width, height } = whatADayIsMadeOf.cover
  const sheet = document.createElement("canvas")
  sheet.width = width * 2
  sheet.height = height * 2
  const context = sheet.getContext("2d")
  if (!context) throw new Error("no 2D canvas")
  context.fillStyle = PAPER
  context.fillRect(0, 0, sheet.width, sheet.height)
  const canvas = document.createElement("canvas")
  for (const { stone, x, y, px } of COVER_STONES) {
    draw(renderer, canvas, stone, { px })
    context.drawImage(canvas, x * 2 - canvas.width / 2, y * 2 - canvas.height / 2)
  }
  await post(file, sheet)
}

async function run() {
  if (!(await loadStoneFields())) throw new Error("the fields did not load")
  const renderer = StoneRenderer.create({ maxBakes: 4 })
  if (!renderer) throw new Error("this browser has no WebGL2")
  const canvas = document.createElement("canvas")
  for (const still of WHAT_A_DAY_STILLS) {
    if (still.refused) {
      if (!drawRefused) continue
      await drawRefused(canvas, still.refused, specOf(still.stone).spec, still.px)
    } else {
      draw(renderer, canvas, still.stone, still)
    }
    await post(still.file, canvas)
  }
  await cover(renderer)
  document.body.textContent = "Done. You can close this page."
  await fetch("/done", { method: "POST" })
}

run().catch((error: unknown) => {
  document.body.textContent = String(error)
  void fetch(`/fail?why=${encodeURIComponent(String(error))}`, { method: "POST" })
})
