import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { createCameraShot, type CameraNotice, type CameraPhase } from "./camera-shot"

const SNAP: PebbleSnap = { id: "s1", storage_path: "u/s1", sort_order: 0 }
const NOW = new Date("2026-12-23T17:52:10.500Z")
const uploaded = { type: "photo", state: "uploaded", snap: SNAP } as const
const failed = { type: "photo", state: "failed" } as const
const refusal = new MomentWriteError("save_moment", { message: "media_quota_exceeded", code: "P0001" })
const lostAnswer = new MomentWriteError("save_moment", { message: "Load failed" })
const settle = () => new Promise((resolve) => setTimeout(resolve, 0))

beforeEach(() => vi.spyOn(console, "error").mockImplementation(() => {}))
afterEach(() => vi.restoreAllMocks())

function camera() {
  const phases: CameraPhase[] = []
  const told: (CameraNotice | null)[] = []
  const steps = {
    save: vi.fn(async (payload: SaveMomentPayload) => {
      void payload
      return "M1"
    }),
    retryUpload: vi.fn(),
    commit: vi.fn(),
    discard: vi.fn(),
    open: vi.fn(),
    tell: (notice: CameraNotice | null) => void told.push(notice),
    onPhase: (phase: CameraPhase) => void phases.push(phase),
  }
  const shot = createCameraShot(() => steps)
  return { shot, steps, told, phase: () => phases.at(-1) }
}

/** A shot whose upload has landed and whose save is running or answered. */
async function taken(c: ReturnType<typeof camera>) {
  c.shot.picked(NOW)
  c.shot.dated(null)
  c.shot.photo(uploaded)
  await settle()
}

describe("a camera shot", () => {
  it("saves once the photo and its date are both known, then opens the kept page", async () => {
    const c = camera()
    c.shot.picked(NOW)
    expect(c.told).toEqual([{ kind: "saving" }])
    c.shot.photo(uploaded)
    expect(c.steps.save).not.toHaveBeenCalled()
    c.shot.dated("2026-12-20T10:00:00.000Z")
    await settle()
    expect(c.steps.save).toHaveBeenCalledExactlyOnceWith({
      happened_at: "2026-12-20T10:00:00Z",
      snaps: [{ id: "s1", storage_path: "u/s1", sort_order: 0 }],
    })
    expect(c.steps.commit).toHaveBeenCalledOnce()
    expect(c.steps.open).toHaveBeenCalledExactlyOnceWith("m1")
    expect(c.told.at(-1)).toBeNull()
    // Still held: the page is on its way out.
    expect(c.phase()).toBe("kept")
  })

  it("dates a photo without EXIF from the shot, also after a late Retry", async () => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(refusal)
    await taken(c)
    c.shot.retry()
    await settle()
    expect(c.steps.save.mock.calls.map(([payload]) => payload.happened_at)).toEqual([
      "2026-12-23T17:52:10Z",
      "2026-12-23T17:52:10Z",
    ])
  })

  it("keeps the file when the upload fails, and Retry uploads again", async () => {
    const c = camera()
    c.shot.picked(NOW)
    c.shot.dated(null)
    c.shot.photo(failed)
    expect(c.told.at(-1)).toEqual({ kind: "failed", reason: "upload" })
    expect(c.steps.discard).not.toHaveBeenCalled()
    c.shot.retry()
    expect(c.steps.retryUpload).toHaveBeenCalledOnce()
    expect(c.told.at(-1)).toEqual({ kind: "saving" })
    c.shot.photo(uploaded)
    await settle()
    expect(c.steps.open).toHaveBeenCalledWith("m1")
  })

  it("saves after a Retry pressed before the photo's date was read", async () => {
    const c = camera()
    c.shot.picked(NOW)
    c.shot.photo(failed)
    // The hook drops the date still being read: it belongs to the first try.
    c.shot.retry()
    c.shot.photo(uploaded)
    await settle()
    expect(c.steps.save).toHaveBeenCalledOnce()
    expect(c.steps.save.mock.calls[0][0].happened_at).toBe("2026-12-23T17:52:10Z")
    expect(c.steps.open).toHaveBeenCalledWith("m1")
  })

  it("keeps the upload when the save fails, and Retry only saves again", async () => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(refusal)
    await taken(c)
    expect(c.told.at(-1)).toEqual({ kind: "failed", reason: "mediaQuotaExceeded" })
    expect(c.steps.discard).not.toHaveBeenCalled()
    c.shot.retry()
    // Two presses: one save.
    c.shot.retry()
    await settle()
    expect(c.steps.retryUpload).not.toHaveBeenCalled()
    expect(c.steps.save).toHaveBeenCalledTimes(2)
    expect(c.steps.open).toHaveBeenCalledExactlyOnceWith("m1")
  })

  it("lets the photo go on Discard, and is ready for another", async () => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(refusal)
    await taken(c)
    c.shot.discard()
    expect(c.steps.discard).toHaveBeenCalledOnce()
    expect(c.told.at(-1)).toBeNull()
    expect(c.phase()).toBe("idle")
    await taken(c)
    expect(c.steps.open).toHaveBeenCalledWith("m1")
  })

  it("does not claim a discarded photo is gone when an answer was lost", async () => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(lostAnswer).mockRejectedValueOnce(refusal)
    await taken(c)
    c.shot.retry()
    await settle()
    c.shot.discard()
    expect(c.told.at(-1)).toEqual({ kind: "lost", notice: "unchecked" })
  })

  it("shows a decision swept away again, and nothing else", async () => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(refusal)
    await taken(c)
    const before = c.told.length
    c.shot.swept()
    expect(c.told.slice(before)).toEqual([{ kind: "failed", reason: "mediaQuotaExceeded" }])
    c.shot.discard()
    c.shot.swept()
    expect(c.told.at(-1)).toBeNull()
  })

  it("ignores Retry and Discard with no decision to take", async () => {
    const c = camera()
    c.shot.retry()
    c.shot.discard()
    c.shot.picked(NOW)
    c.shot.retry()
    c.shot.discard()
    expect(c.steps.retryUpload).not.toHaveBeenCalled()
    expect(c.steps.discard).not.toHaveBeenCalled()
    expect(c.told).toEqual([{ kind: "saving" }])
  })
})

describe("a camera shot after leaving Home", () => {
  it("says it is saved, and never opens a page", async () => {
    const c = camera()
    c.shot.picked(NOW)
    c.shot.dated(null)
    c.shot.photo(uploaded)
    c.shot.left()
    await settle()
    expect(c.steps.open).not.toHaveBeenCalled()
    expect(c.steps.commit).toHaveBeenCalledOnce()
    expect(c.told.at(-1)).toEqual({ kind: "kept", momentId: "m1" })
  })

  it.each([
    [refusal, "notKept"],
    [lostAnswer, "unchecked"],
  ] as const)("says what is true of a save that failed (%s)", async (err, notice) => {
    const c = camera()
    c.steps.save.mockRejectedValueOnce(err)
    c.shot.picked(NOW)
    c.shot.dated(null)
    c.shot.photo(uploaded)
    c.shot.left()
    await settle()
    expect(c.told.at(-1)).toEqual({ kind: "lost", notice })
    expect(c.steps.discard).toHaveBeenCalledOnce()
  })

  it("replaces a Retry that could no longer do anything", async () => {
    const c = camera()
    c.shot.picked(NOW)
    c.shot.photo(failed)
    c.shot.left()
    expect(c.told.at(-1)).toEqual({ kind: "lost", notice: "notKept" })
    c.shot.retry()
    expect(c.steps.retryUpload).not.toHaveBeenCalled()

    const saved = camera()
    saved.steps.save.mockRejectedValueOnce(lostAnswer)
    await taken(saved)
    saved.shot.left()
    expect(saved.told.at(-1)).toEqual({ kind: "lost", notice: "unchecked" })
  })

  it("says so when the upload had not landed", () => {
    const c = camera()
    c.shot.picked(NOW)
    c.shot.left()
    expect(c.told.at(-1)).toEqual({ kind: "lost", notice: "notKept" })
    // An upload that lands later is let go of too.
    expect(c.steps.discard).toHaveBeenCalledOnce()
  })

  it("says nothing with nothing pending", async () => {
    const c = camera()
    c.shot.left()
    c.shot.arrived()
    expect(c.told).toEqual([])
    await taken(c)
    c.shot.left()
    expect(c.told.at(-1)).toBeNull()
  })
})
