import { CONCEPTS, StoneRenderer, loadStoneFields, stoneFor } from "@pbbls/stones"
import type { PictureJob } from "@/lib/stones/pictures/picture-key"
import type { Lean } from "./lean"

export type ToLight = { kind: "open"; fieldsUrl: string; job: PictureJob } | { kind: "draw"; lean: Lean }

export type FromLight = { kind: "ready" } | { kind: "unable" } | { kind: "drawn"; image: ImageBitmap } | { kind: "lost" }

let draw: ((lean: Lean) => ImageBitmap | null) | null = null

/** The same drawing as the kept picture's (`painter.ts`), so that one replaces the other unseen. */
async function open(fieldsUrl: string, { inputs, density, night }: PictureJob): Promise<FromLight> {
  if (typeof DecompressionStream === "undefined") return { kind: "unable" }
  if (!(await loadStoneFields(fieldsUrl))) return { kind: "lost" }
  const renderer = StoneRenderer.create({ maxBakes: 1 })
  if (!renderer) return { kind: "unable" }
  const canvas = new OffscreenCanvas(1, 1)
  const { material, spec, view } = stoneFor(inputs)
  draw = (lean) =>
    renderer.draw(canvas, CONCEPTS[material], spec, { ...view, dpr: density, night, tilt: [lean[0], lean[1]] })
      ? canvas.transferToImageBitmap()
      : null
  return { kind: "ready" }
}

function drawn(lean: Lean): FromLight {
  const image = draw?.(lean)
  return image ? { kind: "drawn", image } : { kind: "lost" }
}

self.onmessage = async ({ data }: MessageEvent<ToLight>) => {
  let said: FromLight
  try {
    said = data.kind === "open" ? await open(data.fieldsUrl, data.job) : drawn(data.lean)
  } catch (error) {
    // A stone that cannot be drawn leaned will not be on a second try.
    console.warn("[stones] the light cannot be drawn:", error)
    said = { kind: "unable" }
  }
  self.postMessage(said, { transfer: said.kind === "drawn" ? [said.image] : [] })
}
