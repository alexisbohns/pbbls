import { afterEach, describe, expect, it, vi } from "vitest"
import { createVoiceCapture, type CaptureHandlers } from "./capture"
import type { Recording } from "./recording"
import type { VoiceFile } from "./voice-file"

function setup(keep: CaptureHandlers["keep"] = async () => {}) {
  let state: Recording = { status: "idle" }
  const listeners = new Set<() => void>()
  const become = (next: Recording) => {
    state = next
    listeners.forEach((listener) => listener())
  }
  const said: Recording = { status: "done", blob: new Blob(["sound"]), durationMs: 4000, startedAt: "2026-12-28T09:00:00.000Z" }
  const recorder = {
    state: () => state,
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => void listeners.delete(listener)
    },
    start: vi.fn(() => become({ status: "asking" })),
    stop: vi.fn(),
    reset: vi.fn(() => become({ status: "idle" })),
  }
  const files: VoiceFile[] = []
  const deps = {
    makeFile: vi.fn<CaptureHandlers["makeFile"]>((voice) => {
      const file: VoiceFile = { ...voice, voiceId: `v${files.length + 1}`, upload: vi.fn(), discard: vi.fn() }
      files.push(file)
      return file
    }),
    keep: vi.fn(keep),
    onLeave: vi.fn(),
    discard: vi.fn<CaptureHandlers["discard"]>(),
    onLost: vi.fn(),
  }
  const capture = createVoiceCapture(recorder)
  capture.use(deps)
  const detach = capture.attach()
  const record = () => {
    capture.open()
    become({ status: "recording", elapsedMs: 2000 })
  }
  const settle = () => new Promise((resolve) => setTimeout(resolve))
  return { capture, deps, recorder, files, detach, become, said, record, settle }
}

afterEach(() => vi.restoreAllMocks())
const quiet = () => vi.spyOn(console, "error").mockImplementation(() => {})

describe("a voice, from the tap", () => {
  it("is kept when the recording stops, then the recorder closes", async () => {
    const { capture, deps, recorder, files, become, said, record, settle } = setup()
    expect(capture.phase()).toBe("closed")
    record()
    expect(capture.phase()).toBe("open")
    capture.stop()
    become(said)
    expect(capture.phase()).toBe("keeping")
    expect(deps.keep).toHaveBeenCalledWith(files[0], null)
    await settle()
    expect(capture.phase()).toBe("closed")
    expect(recorder.reset).toHaveBeenCalled()
    expect(deps.discard).not.toHaveBeenCalled()
    expect(deps.onLeave).not.toHaveBeenCalled()
  })

  it("stays, with the same file, until a retry goes through", async () => {
    quiet()
    const { capture, deps, files, become, said, record, settle } = setup()
    deps.keep.mockRejectedValueOnce(new Error("offline"))
    record()
    become(said)
    await settle()
    expect(capture.phase()).toBe("failed")
    capture.keep()
    capture.keep()
    await settle()
    expect(capture.phase()).toBe("closed")
    expect(deps.keep.mock.calls.map(([file]) => file)).toEqual([files[0], files[0]])
    expect(deps.makeFile).toHaveBeenCalledOnce()
  })

  it("is thrown away, file and all, only when asked to", async () => {
    quiet()
    const { capture, deps, files, become, said, record, settle } = setup(async () => Promise.reject(new Error("offline")))
    record()
    capture.discard()
    expect(capture.phase()).toBe("open")
    become(said)
    await settle()
    capture.discard()
    expect(deps.discard.mock.calls).toEqual([[files[0]]])
    expect(capture.phase()).toBe("closed")
    expect(deps.onLeave).toHaveBeenCalledWith(null)
  })

  it("can be tried again after a refusal, or a word too short", () => {
    const { capture, recorder, become } = setup()
    capture.open()
    become({ status: "denied" })
    expect(capture.phase()).toBe("open")
    capture.again()
    become({ status: "tooShort" })
    capture.again()
    expect(recorder.start).toHaveBeenCalledTimes(3)
  })
})

describe("the recorder's own button", () => {
  it("never opens a recorder that is closing: a second Enter keeps the first voice", async () => {
    const { capture, deps, recorder, become, said, record, settle } = setup()
    record()
    capture.stop()
    become(said)
    await settle()
    capture.again()
    expect(capture.phase()).toBe("closed")
    expect(recorder.start).toHaveBeenCalledOnce()
    expect(deps.keep).toHaveBeenCalledOnce()
  })
})

describe("closing the recorder", () => {
  it("stops and asks, and keeps on a yes, on the way to where the person was going", async () => {
    const { capture, deps, recorder, files, become, said, record, settle } = setup()
    record()
    expect(capture.close("/souls")).toBe(true)
    expect(capture.close()).toBe(true)
    expect(recorder.stop).toHaveBeenCalledOnce()
    become(said)
    expect(capture.phase()).toBe("question")
    expect(deps.keep).not.toHaveBeenCalled()
    capture.keep()
    expect(deps.keep).toHaveBeenCalledWith(files[0], "/souls")
    await settle()
    expect(capture.phase()).toBe("closed")
  })

  it("throws it away on a no, and leaves", () => {
    const { capture, deps, files, become, said, record } = setup()
    record()
    capture.close("/souls")
    become(said)
    capture.discard()
    expect(deps.discard.mock.calls).toEqual([[files[0]]])
    expect(deps.onLeave).toHaveBeenCalledWith("/souls")
  })

  it("just closes when nothing was said: too short, asking, refused", () => {
    for (const status of ["asking", "denied", "failed", "tooShort"] as const) {
      const { capture, deps, become } = setup()
      capture.open()
      become({ status })
      expect(capture.close()).toBe(false)
      expect(capture.phase()).toBe("closed")
      expect(deps.onLeave).toHaveBeenCalledOnce()
    }
    const { capture, become, record } = setup()
    record()
    capture.close()
    become({ status: "tooShort" })
    expect(capture.phase()).toBe("closed")
  })

  it("says so when what was said while closing gives nothing, and then lets go", () => {
    const { capture, deps, become, record } = setup()
    record()
    capture.close("/souls")
    become({ status: "failed" })
    expect(capture.phase()).toBe("open")
    expect(deps.onLeave).not.toHaveBeenCalled()
    expect(capture.close()).toBe(false)
    expect(deps.onLeave).toHaveBeenCalledWith(null)
  })

  it("asks again about a voice that could not be kept, and waits for one being kept", async () => {
    quiet()
    const { capture, deps, become, said, record, settle } = setup()
    deps.keep.mockRejectedValueOnce(new Error("offline"))
    record()
    become(said)
    expect(capture.close()).toBe(true)
    expect(capture.phase()).toBe("keeping")
    await settle()
    expect(capture.phase()).toBe("failed")
    capture.close()
    expect(capture.phase()).toBe("question")
  })
})

describe("a page that goes away", () => {
  it("says so when a voice being kept then fails", async () => {
    quiet()
    const { deps, files, detach, become, said, record, settle } = setup(async () => Promise.reject(new Error("offline")))
    record()
    become(said)
    detach()
    await settle()
    expect(deps.onLost).toHaveBeenCalledWith(files[0])
  })

  it("hands over a voice nobody kept, or answered about", async () => {
    quiet()
    const asked = setup()
    asked.record()
    asked.capture.close()
    asked.become(asked.said)
    asked.detach()
    expect(asked.deps.onLost).toHaveBeenCalledWith(asked.files[0])

    const { deps, files, detach, become, said, record, settle } = setup(async () => Promise.reject(new Error("offline")))
    record()
    become(said)
    await settle()
    detach()
    expect(deps.onLost).toHaveBeenCalledWith(files[0])
  })
})
