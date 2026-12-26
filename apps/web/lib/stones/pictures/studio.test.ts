import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { PictureJob } from "./picture-key"
import type { FromStudio, ToStudio } from "./studio.worker"

const JOB: PictureJob = {
  inputs: { positiveness: 1, intensity: 2, families: ["joy"], strokes: null, pebbleId: "a", displayed: 44 },
  density: 2,
  night: false,
}

/** A worker that does what the test says to each message. */
class FakeWorker {
  static made: FakeWorker[] = []
  static born: (worker: FakeWorker) => void = () => {}
  static told: (worker: FakeWorker, message: ToStudio) => void = () => {}
  onmessage: ((event: { data: FromStudio }) => void) | null = null
  onerror: ((event: { message: string; preventDefault: () => void }) => void) | null = null
  terminate = vi.fn()
  constructor() {
    FakeWorker.made.push(this)
    queueMicrotask(() => FakeWorker.born(this))
  }
  postMessage(message: ToStudio) {
    queueMicrotask(() => FakeWorker.told(this, message))
  }
  say = (data: FromStudio) => this.onmessage?.({ data })
  breakDown = () => this.onerror?.({ message: "no file", preventDefault: () => {} })
}

describe("openStudio", () => {
  beforeEach(() => {
    vi.resetModules()
    vi.useFakeTimers()
    vi.stubGlobal("Worker", FakeWorker)
    vi.stubGlobal("OffscreenCanvas", class {})
    vi.stubGlobal("window", { location: { origin: "https://pebbles.test" } })
    vi.spyOn(console, "warn").mockImplementation(() => {})
    FakeWorker.made = []
    FakeWorker.born = () => {}
    FakeWorker.told = (worker, message) => message.kind === "open" && worker.say({ kind: "ready" })
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  it("does not wait for a worker that broke before it was spoken to", async () => {
    const { openStudio } = await import("./studio")
    FakeWorker.born = (worker) => worker.breakDown()
    FakeWorker.told = () => {}
    await expect(openStudio()).rejects.toThrow("no file")
    expect(FakeWorker.made[0].terminate).toHaveBeenCalled()
  })

  it("gives up on a worker that never answers", async () => {
    const { openStudio } = await import("./studio")
    const { StudioLost } = await import("./studio-types")
    const studio = await openStudio()
    const painted = studio!.paint(JOB).catch((error: unknown) => error)
    await vi.advanceTimersByTimeAsync(30_000)
    expect(await painted).toBeInstanceOf(StudioLost)
  })

  it("ends a stone under way when it is closed", async () => {
    const { openStudio } = await import("./studio")
    const studio = await openStudio()
    const painted = studio!.paint(JOB)
    studio!.close()
    await expect(painted).rejects.toThrow("closed")
  })
})
