import type { PictureJob } from "@/lib/stones/pictures/picture-key"
import { fieldsUrl } from "@/lib/stones/pictures/studio"
import { withTimeout } from "@/lib/utils/with-timeout"
import type { Lean } from "./lean"
import type { FromLight, ToLight } from "./light.worker"

/** Draws one stone again and again, as its light leans. */
export interface LightStudio {
  /** One at a time. Rejects when it can draw no more. */
  draw: (lean: Lean) => Promise<ImageBitmap>
  /** Gives back all its memory. */
  close: () => void
}

const PATIENCE = 30_000
/** After that many failures the stones of this visit stay still. */
const FAILURES = 3
let failures = 0

/**
 * Null when there will be no light: this browser's workers cannot draw, or it
 * failed too often. Never on the page itself: building a matter there freezes
 * it, which a light is not worth. The kept picture stays.
 */
export async function openLightStudio(job: PictureJob): Promise<LightStudio | null> {
  if (failures >= FAILURES || typeof Worker === "undefined" || typeof OffscreenCanvas === "undefined") return null
  let worker: Worker | null = null
  try {
    const url = await withTimeout(fieldsUrl(), PATIENCE, "stones.fieldsUrl")
    const made = new Worker(new URL("./light.worker.ts", import.meta.url), { type: "module" })
    worker = made
    const ask = (message: ToLight) =>
      withTimeout(
        new Promise<FromLight>((resolve, reject) => {
          made.onmessage = ({ data }: MessageEvent<FromLight>) => resolve(data)
          made.onerror = (event) => {
            event.preventDefault()
            reject(new Error(event.message || "the worker stopped"))
          }
          made.postMessage(message)
        }),
        PATIENCE,
        `stones.light.${message.kind}`,
      )

    const opened = await ask({ kind: "open", fieldsUrl: url, job })
    if (opened.kind === "unable") failures = FAILURES
    if (opened.kind !== "ready") throw new Error(`the light did not open: ${opened.kind}`)
    return {
      async draw(lean) {
        try {
          const said = await ask({ kind: "draw", lean })
          if (said.kind === "drawn") return said.image
          throw new Error(`the light went out: ${said.kind}`)
        } catch (error) {
          failures++
          throw error
        }
      },
      close: () => made.terminate(),
    }
  } catch (error) {
    failures++
    console.warn("[stones] no light for now:", error)
    worker?.terminate()
    return null
  }
}
