import { StonePainter } from "./painter"
import type { PictureJob } from "./picture-key"
import { StudioLost, type StoneImage } from "./studio-types"

export type ToStudio = { kind: "open"; fieldsUrl: string } | { kind: "paint"; job: PictureJob }

export type FromStudio =
  | { kind: "ready" }
  | { kind: "unable" }
  | { kind: "painted"; image: StoneImage }
  | { kind: "failed"; message: string }
  | { kind: "lost" }

let painter: StonePainter | null = null

async function answer(message: ToStudio): Promise<FromStudio> {
  if (message.kind === "open") {
    try {
      painter = await StonePainter.open(message.fieldsUrl)
      return { kind: painter ? "ready" : "unable" }
    } catch (error) {
      return { kind: error instanceof StudioLost ? "lost" : "unable" }
    }
  }
  if (!painter) return { kind: "lost" }
  try {
    return { kind: "painted", image: await painter.paint(message.job) }
  } catch (error) {
    if (error instanceof StudioLost) return { kind: "lost" }
    return { kind: "failed", message: error instanceof Error ? error.message : String(error) }
  }
}

self.onmessage = async ({ data }: MessageEvent<ToStudio>) => {
  const said = await answer(data)
  const transfer = said.kind === "painted" && !(said.image instanceof Blob) ? [said.image] : []
  try {
    self.postMessage(said, { transfer })
  } catch (error) {
    // Thrown in here it would reach nobody, and the page would wait for nothing.
    self.postMessage({ kind: "failed", message: String(error) } satisfies FromStudio)
  }
}
