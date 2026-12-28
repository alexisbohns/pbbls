import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { createVoiceRecorder, type RecorderDeps } from "./recorder"

/** A microphone, a recorder and a page, with nothing real behind them. */
class FakeTrack extends EventTarget {
  stopped = false
  stop() {
    this.stopped = true
  }
}
class FakeRecorder extends EventTarget {
  state: "inactive" | "recording" = "inactive"
  startedWith: unknown[] | null = null
  start(...args: unknown[]) {
    this.startedWith = args
    this.state = "recording"
  }
  /** The browser's own answers, a little later. */
  stop() {
    if (this.state === "inactive") throw new Error("InvalidStateError")
    this.state = "inactive"
    setTimeout(() => this.finish(), 5)
  }
  finish(bytes = "sound") {
    this.state = "inactive"
    this.dispatchEvent(Object.assign(new Event("dataavailable"), { data: new Blob([bytes]) }))
    this.dispatchEvent(new Event("stop"))
  }
}

function setup(over: Partial<RecorderDeps> = {}) {
  const track = new FakeTrack()
  const recorder = new FakeRecorder()
  const page = { hidden: false, listeners: new Set<() => void>() }
  const meter = { read: () => 0.5, close: vi.fn() }
  const deps = {
    getUserMedia: vi.fn(async () => ({ getTracks: () => [track] }) as unknown as MediaStream),
    createRecorder: vi.fn(() => recorder as unknown as MediaRecorder),
    createMeter: vi.fn(() => meter),
    now: () => performance.now(),
    after: (ms: number, run: () => void) => {
      const timer = setTimeout(run, ms)
      return () => clearTimeout(timer)
    },
    isPageHidden: () => page.hidden,
    onPageLeft: (listener: () => void) => {
      page.listeners.add(listener)
      return () => page.listeners.delete(listener)
    },
    prepare: vi.fn<RecorderDeps["prepare"]>(async (raw, ms) => ({ blob: raw, durationMs: ms, repackaged: true })),
    hush: vi.fn(),
    ...over,
  } satisfies RecorderDeps
  const voice = createVoiceRecorder(deps)
  const seen: string[] = []
  voice.subscribe(() => seen.push(voice.state().status))
  const begin = async () => {
    voice.start()
    await vi.advanceTimersByTimeAsync(0)
  }
  return { voice, deps, track, recorder, page, meter, seen, begin }
}

beforeEach(() => {
  vi.useFakeTimers({ now: new Date("2026-12-28T09:00:00Z") })
})
afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe("a recording", () => {
  it("asks for the microphone, records in one piece, and gives the file", async () => {
    const { voice, deps, recorder, begin } = setup()
    voice.start()
    expect(voice.state().status).toBe("asking")
    expect(deps.getUserMedia).toHaveBeenCalledOnce()
    await begin()
    expect(voice.state()).toEqual({ status: "recording", elapsedMs: 0 })
    // No timeslice: the file is written whole, as the format trial did.
    expect(recorder.startedWith).toEqual([])
    await vi.advanceTimersByTimeAsync(4000)
    voice.stop()
    await vi.advanceTimersByTimeAsync(10)
    expect(voice.state()).toMatchObject({ status: "done", durationMs: 4000, startedAt: "2026-12-28T09:00:00.000Z" })
  })

  it("stops by itself at 59.5 s and keeps the recording", async () => {
    const { voice, recorder, begin } = setup()
    await begin()
    await vi.advanceTimersByTimeAsync(59_499)
    expect(recorder.state).toBe("recording")
    await vi.advanceTimersByTimeAsync(1)
    expect(recorder.state).toBe("inactive")
    await vi.advanceTimersByTimeAsync(10)
    expect(voice.state()).toMatchObject({ status: "done", durationMs: 59_500 })
  })

  it("counts the seconds, once each", async () => {
    const { voice, seen, begin } = setup()
    await begin()
    seen.length = 0
    await vi.advanceTimersByTimeAsync(10_000)
    expect(seen).toHaveLength(10)
    expect(voice.state()).toMatchObject({ status: "recording", elapsedMs: 9_500 })
  })

  it("throws away less than a second, without preparing a file", async () => {
    const { voice, deps, track, begin } = setup()
    await begin()
    await vi.advanceTimersByTimeAsync(999)
    voice.stop()
    await vi.advanceTimersByTimeAsync(10)
    expect(voice.state().status).toBe("tooShort")
    expect(deps.prepare).not.toHaveBeenCalled()
    expect(track.stopped).toBe(true)
  })

  it("holds the length to what the server accepts, and refuses a file that is too short", async () => {
    for (const [ms, status] of [[60_040, "done"], [900, "tooShort"]] as const) {
      const { voice, begin } = setup({ prepare: async (raw) => ({ blob: raw, durationMs: ms, repackaged: true }) })
      await begin()
      await vi.advanceTimersByTimeAsync(2000)
      voice.stop()
      await vi.advanceTimersByTimeAsync(10)
      expect(voice.state().status).toBe(status)
      if (status === "done") expect(voice.state()).toMatchObject({ durationMs: 60_000 })
    }
  })

  it("prepares the file once", async () => {
    const { voice, deps, recorder, begin } = setup()
    await begin()
    await vi.advanceTimersByTimeAsync(2000)
    voice.stop()
    voice.stop()
    await vi.advanceTimersByTimeAsync(10)
    recorder.dispatchEvent(new Event("stop"))
    voice.stop()
    await vi.advanceTimersByTimeAsync(5000)
    expect(deps.prepare).toHaveBeenCalledOnce()
    expect(voice.state().status).toBe("done")
  })

  it("a second start while asking or recording does nothing", async () => {
    const { voice, deps, begin } = setup()
    voice.start()
    voice.start()
    await begin()
    voice.start()
    expect(deps.getUserMedia).toHaveBeenCalledOnce()
    await vi.advanceTimersByTimeAsync(2000)
    voice.stop()
    // Still being prepared.
    voice.start()
    await vi.advanceTimersByTimeAsync(10)
    expect(deps.getUserMedia).toHaveBeenCalledOnce()
    expect(voice.state().status).toBe("done")
  })

  it("quiets every voice before it starts", () => {
    const { voice, deps } = setup()
    voice.start()
    expect(deps.hush).toHaveBeenCalledOnce()
  })
})

describe("what ends a recording", () => {
  it("keeps what was said when the page is hidden or the microphone is lost", async () => {
    const ends = {
      hidden: ({ page }: ReturnType<typeof setup>) => page.listeners.forEach((leave) => leave()),
      // The recorder then stops by itself, with its data.
      ended: ({ track, recorder }: ReturnType<typeof setup>) => {
        recorder.state = "inactive"
        track.dispatchEvent(new Event("ended"))
        recorder.finish()
      },
      endedFirst: ({ track }: ReturnType<typeof setup>) => track.dispatchEvent(new Event("ended")),
      error: ({ recorder }: ReturnType<typeof setup>) => recorder.dispatchEvent(new Event("error")),
    }
    for (const end of Object.values(ends)) {
      const made = setup()
      await made.begin()
      await vi.advanceTimersByTimeAsync(3000)
      end(made)
      await vi.advanceTimersByTimeAsync(10)
      expect(made.voice.state()).toMatchObject({ status: "done", durationMs: 3000 })
      expect(made.track.stopped).toBe(true)
      expect(made.page.listeners.size).toBe(0)
    }
  })

  it("does not wait for ever for a recorder that never says it stopped", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const { voice, recorder, track, begin } = setup()
    recorder.stop = () => {
      recorder.state = "inactive"
      recorder.dispatchEvent(Object.assign(new Event("dataavailable"), { data: new Blob(["sound"]) }))
    }
    await begin()
    await vi.advanceTimersByTimeAsync(3000)
    voice.stop()
    await vi.advanceTimersByTimeAsync(5000)
    expect(voice.state()).toMatchObject({ status: "done", durationMs: 3000 })
    expect(track.stopped).toBe(true)
  })

  it("fails when the recorder gave nothing", async () => {
    const { voice, recorder, begin } = setup()
    recorder.stop = () => recorder.finish("")
    await begin()
    await vi.advanceTimersByTimeAsync(3000)
    voice.stop()
    await vi.advanceTimersByTimeAsync(10)
    expect(voice.state().status).toBe("failed")
  })
})

describe("the microphone", () => {
  const refusal = (name: string) => async () => Promise.reject(Object.assign(new Error("no"), { name }))

  it("says a refusal and a missing microphone apart", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    for (const [name, status] of [["NotAllowedError", "denied"], ["NotFoundError", "failed"], ["NotReadableError", "failed"]]) {
      const { voice, begin } = setup({ getUserMedia: refusal(name) })
      await begin()
      expect(voice.state().status).toBe(status)
    }
  })

  it("is released on stop, failure and unmount", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const stopped = setup()
    await stopped.begin()
    await vi.advanceTimersByTimeAsync(2000)
    stopped.voice.stop()
    await vi.advanceTimersByTimeAsync(10)

    const failed = setup({
      createRecorder: () => {
        throw new Error("NotSupportedError")
      },
    })
    await failed.begin()
    expect(failed.voice.state().status).toBe("failed")

    const left = setup()
    await left.begin()
    left.voice.reset()
    expect(left.voice.state().status).toBe("idle")
    expect(left.page.listeners.size).toBe(0)

    for (const { track } of [stopped, failed, left]) expect(track.stopped).toBe(true)
    for (const { meter } of [stopped, left]) expect(meter.close).toHaveBeenCalledOnce()
    await vi.advanceTimersByTimeAsync(70_000)
    expect(left.deps.prepare).not.toHaveBeenCalled()
  })

  it("is released at once when granted after the recorder was closed", async () => {
    const { voice, track, deps, begin } = setup()
    voice.start()
    voice.reset()
    await vi.advanceTimersByTimeAsync(0)
    expect(track.stopped).toBe(true)
    expect(deps.createRecorder).not.toHaveBeenCalled()
    expect(voice.state().status).toBe("idle")
    // And the next one is not disturbed.
    await begin()
    expect(voice.state().status).toBe("recording")
  })

  it("is released when granted to a page nobody looks at", async () => {
    const { voice, track, page, begin } = setup()
    page.hidden = true
    await begin()
    expect(track.stopped).toBe(true)
    expect(voice.state().status).toBe("idle")
  })

  it("can be read for its level, which never stops a recording", async () => {
    const { voice, begin } = setup()
    expect(voice.level()).toBe(0)
    await begin()
    expect(voice.level()).toBe(0.5)

    vi.spyOn(console, "warn").mockImplementation(() => {})
    const broken = setup({
      createMeter: () => {
        throw new Error("no AudioContext")
      },
    })
    await broken.begin()
    expect(broken.voice.state().status).toBe("recording")
    expect(broken.voice.level()).toBe(0)
  })
})
