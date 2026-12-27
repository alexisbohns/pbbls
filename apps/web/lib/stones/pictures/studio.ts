import { withTimeout } from "@/lib/utils/with-timeout"
import { StudioLost, type OpenStudio, type Studio, type StoneImage } from "./studio-types"
import type { FromStudio, ToStudio } from "./studio.worker"

/** The address is made whole here: a worker's own may be a blob, which has no root to start from. */
export const fieldsUrl = async () => {
  const { DEFAULT_FIELDS_URL } = await import("@pbbls/stones/fields")
  return new URL(DEFAULT_FIELDS_URL, window.location.origin).href
}

/**
 * Worker starts that may fail before the page draws instead. Drawing there
 * freezes it for up to a second and a half on a phone, and a start can fail in
 * passing: no network yet, or a service worker that is being replaced.
 */
const FAILED_STARTS = 3
let failedStarts = 0
/** This browser's workers have no WebGL: no use starting one each time. */
let workersUnable = false

/** Longer than any phone takes. Past it the studio is dead, or the network is: nothing else would say so. */
const PATIENCE = 30_000

/** Draws in a worker, so the page never waits for a stone. Null when this browser's workers cannot draw. */
async function openWorkerStudio(): Promise<Studio | null> {
  if (workersUnable || typeof Worker === "undefined" || typeof OffscreenCanvas === "undefined") return null
  // Before the worker: whatever fails here must not leave one behind.
  const url = await withTimeout(fieldsUrl(), PATIENCE, "stones.fieldsUrl")
  const worker = new Worker(new URL("./studio.worker.ts", import.meta.url), { type: "module" })
  const send = (message: ToStudio) => worker.postMessage(message)
  let answer: ((message: FromStudio) => void) | null = null
  let fail: ((error: Error) => void) | null = null
  let dead: Error | null = null
  const ask = (message: ToStudio) => {
    const said = new Promise<FromStudio>((resolve, reject) => {
      answer = resolve
      fail = reject
      if (dead) reject(dead)
      else send(message)
    })
    return withTimeout(said, PATIENCE, `stones.${message.kind}`).catch((error: Error) => {
      throw error instanceof StudioLost ? error : new StudioLost(error.message)
    })
  }
  worker.onmessage = ({ data }: MessageEvent<FromStudio>) => answer?.(data)
  worker.onerror = (event) => {
    event.preventDefault()
    dead = new StudioLost(event.message || "the worker stopped")
    fail?.(dead)
  }

  const opened = await ask({ kind: "open", fieldsUrl: url }).catch((error: Error) => error)
  if (opened instanceof Error) {
    worker.terminate()
    if (++failedStarts < FAILED_STARTS) throw opened
    console.warn("[stones] the worker does not start, drawing on the page:", opened)
    return null
  }
  if (opened.kind !== "ready") {
    worker.terminate()
    if (opened.kind === "lost") throw new StudioLost("a file did not load")
    workersUnable = true
    return null
  }
  failedStarts = 0

  return {
    async paint(job) {
      const said = await ask({ kind: "paint", job })
      if (said.kind === "painted") return said.image
      if (said.kind === "failed") throw new Error(said.message)
      throw new StudioLost()
    },
    close: () => {
      worker.terminate()
      fail?.(new StudioLost("closed"))
    },
  }
}

/** Draws on the page itself, for the browsers whose workers have no WebGL. */
async function openPageStudio(): Promise<Studio | null> {
  const { StonePainter } = await import("./painter")
  const painter = await withTimeout(StonePainter.open(await fieldsUrl()), PATIENCE, "stones.openOnPage")
  if (!painter) return null
  const breath = () => new Promise<void>((resolve) => setTimeout(resolve, 60))
  return {
    async paint(job): Promise<StoneImage> {
      await breath()
      return painter.paint(job)
    },
    close: () => painter.close(),
  }
}

export const openStudio: OpenStudio = async () => (await openWorkerStudio()) ?? (await openPageStudio())
