import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { createVoiceFile, type VoiceFileDeps } from "./voice-file"

const blob = new Blob(["sound"], { type: "audio/mp4" })
const PATH = "alice/v1/voice.m4a"
const NOTE = { id: "v1", storage_path: PATH, duration_ms: 4905 }

function setup(uploadVoice: VoiceFileDeps["uploadVoice"] = async (_, id) => ({ id, storage_path: PATH })) {
  const deps = { uploadVoice: vi.fn(uploadVoice), removeVoiceFile: vi.fn(async () => {}) }
  const file = createVoiceFile({ blob, durationMs: 4905, voiceId: "v1", startedAt: "2026-12-28T09:00:00.000Z" }, () => deps)
  return { deps, file }
}

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

describe("a recording on its way", () => {
  it("sends the same bytes under the same id at every retry", async () => {
    const { deps, file } = setup()
    deps.uploadVoice.mockRejectedValueOnce(new Error("offline"))
    await expect(file.upload()).rejects.toThrow("offline")
    await expect(file.upload()).resolves.toEqual(NOTE)
    expect(deps.uploadVoice.mock.calls).toEqual([[blob, "v1"], [blob, "v1"]])
    expect(deps.uploadVoice.mock.calls[1][0]).toBe(blob)
  })

  it("is uploaded once", async () => {
    const { deps, file } = setup()
    await Promise.all([file.upload(), file.upload()])
    await file.upload()
    expect(deps.uploadVoice).toHaveBeenCalledOnce()
  })

  it("can be tried again when the first try never answers", async () => {
    const { deps, file } = setup()
    deps.uploadVoice.mockImplementationOnce(() => new Promise(() => {}))
    const first = expect(file.upload()).rejects.toThrow("voice upload")
    await vi.advanceTimersByTimeAsync(60_000)
    await first
    await expect(file.upload()).resolves.toEqual(NOTE)
  })

  it("takes its file away when discarded, whenever it lands", async () => {
    const sent = setup()
    await sent.file.upload()
    sent.file.discard()
    expect(sent.deps.removeVoiceFile).toHaveBeenCalledWith("v1")

    let land = () => {}
    const late = setup((_, id) => new Promise((resolve) => (land = () => resolve({ id, storage_path: PATH }))))
    void late.file.upload()
    late.file.discard()
    expect(late.deps.removeVoiceFile).toHaveBeenCalledTimes(1)
    land()
    await vi.advanceTimersByTimeAsync(0)
    expect(late.deps.removeVoiceFile).toHaveBeenCalledTimes(2)

    const never = setup()
    never.file.discard()
    expect(never.deps.removeVoiceFile).not.toHaveBeenCalled()
  })

  it("takes its file away even when the upload's answer was lost", async () => {
    const { deps, file } = setup(async () => Promise.reject(new Error("offline")))
    await expect(file.upload()).rejects.toThrow("offline")
    file.discard()
    expect(deps.removeVoiceFile).toHaveBeenCalledWith("v1")
  })
})
