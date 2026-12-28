import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import { createLostSave, type VoiceHolder } from "./lost-save"

const lost = () => new MomentWriteError("save_moment", { message: "Failed to fetch" })
const refused = (message = "media_quota_exceeded") => new MomentWriteError("save_moment", { message, code: "P0001" })

function setup(holders: Record<string, VoiceHolder> = {}) {
  const deps = {
    findVoiceHolder: vi.fn(async (id: string): Promise<VoiceHolder | null> => holders[id] ?? null),
    saveMoment: vi.fn(async (payload: SaveMomentPayload) => payload.id ?? "m9"),
    deleteMoment: vi.fn(async () => {}),
    removeVoiceFile: vi.fn(async () => {}),
  }
  const saves = createLostSave()
  saves.use(deps)
  const lose = (voiceId: string) => saves.send(voiceId, () => Promise.reject(lost())).catch(() => {})
  return { deps, saves, lose, holders }
}
/** Past the second look for a voice nobody holds yet. */
const later = async <T>(work: Promise<T>): Promise<T> => {
  await vi.advanceTimersByTimeAsync(3000)
  return work
}

beforeEach(() => {
  vi.useFakeTimers()
  vi.spyOn(console, "error").mockImplementation(() => {})
})
afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe("giving up a voice whose save was never answered", () => {
  it("deletes the moment it made when the voice is all it holds", async () => {
    const { deps, saves, lose } = setup({ v1: { momentId: "m1", onlyVoice: true } })
    await lose("v1")
    await expect(saves.undo(true)).resolves.toBe("gone")
    expect(deps.deleteMoment).toHaveBeenCalledWith("m1")
    expect(deps.saveMoment).not.toHaveBeenCalled()
    expect(deps.removeVoiceFile).toHaveBeenCalledWith("v1")
    expect(saves.has()).toBe(false)
  })

  it("only takes the voice off a moment that holds something else, or that was there before", async () => {
    for (const [onlyVoice, canDelete] of [[false, true], [true, false]] as const) {
      const { deps, saves, lose } = setup({ v1: { momentId: "m1", onlyVoice } })
      await lose("v1")
      await expect(saves.undo(canDelete)).resolves.toBe("left")
      expect(deps.deleteMoment).not.toHaveBeenCalled()
      expect(deps.saveMoment).toHaveBeenCalledWith({ id: "m1", remove_voice: true })
    }
  })

  it("touches no moment when none holds this voice", async () => {
    const { deps, saves, lose } = setup({ other: { momentId: "m1", onlyVoice: true } })
    await lose("v1")
    await expect(later(saves.undo(true))).resolves.toBe("gone")
    expect(deps.deleteMoment).not.toHaveBeenCalled()
    expect(deps.saveMoment).not.toHaveBeenCalled()
  })

  it("looks again a little later, for a save that lands after its answer was given up", async () => {
    const { deps, saves, lose, holders } = setup()
    await lose("v1")
    const undone = saves.undo(true)
    await vi.advanceTimersByTimeAsync(1000)
    expect(deps.removeVoiceFile).not.toHaveBeenCalled()
    holders.v1 = { momentId: "m1", onlyVoice: true }
    await expect(later(undone)).resolves.toBe("gone")
    expect(deps.deleteMoment).toHaveBeenCalledWith("m1")
    expect(deps.removeVoiceFile).toHaveBeenCalledOnce()
  })

  it("is over once the moment found earlier is deleted, and not when that moment has no more voice", async () => {
    const holders: Record<string, VoiceHolder> = { v1: { momentId: "m1", onlyVoice: true } }
    for (const [voices, answer] of [[holders, "gone"], [{}, "left"]] as const) {
      const { saves, lose, holders: now } = setup({ ...holders })
      await lose("v1")
      await saves.send(undefined, () => Promise.reject(lost())).catch(() => {})
      if (!("v1" in voices)) delete now.v1
      await expect(later(saves.undo(true))).resolves.toBe(answer)
    }
  })

  it("leaves the file when it cannot tell whether a moment took it", async () => {
    const { deps, saves, lose } = setup()
    deps.findVoiceHolder.mockRejectedValue(new Error("offline"))
    await lose("v1")
    await saves.undo(true)
    expect(deps.removeVoiceFile).not.toHaveBeenCalled()
  })

  it("does not hold the next voice while the file is being removed", async () => {
    const { deps, saves, lose } = setup({ v1: { momentId: "m1", onlyVoice: true } })
    deps.removeVoiceFile.mockReturnValue(new Promise(() => {}))
    await lose("v1")
    await expect(saves.undo(true)).resolves.toBe("gone")
    await expect(saves.send("v2", async () => "m2")).resolves.toBe("m2")
  })

  it("does not claim it is gone when the look-up or the removal fails, or never answers", async () => {
    const down = setup()
    down.deps.findVoiceHolder.mockRejectedValue(new Error("offline"))
    await down.lose("v1")
    await expect(down.saves.undo(true)).resolves.toBe("unknown")

    const kept = setup({ v1: { momentId: "m1", onlyVoice: true } })
    kept.deps.deleteMoment.mockRejectedValue(new Error("offline"))
    await kept.lose("v1")
    await expect(kept.saves.undo(true)).resolves.toBe("unknown")

    const silent = setup()
    silent.deps.findVoiceHolder.mockReturnValue(new Promise(() => {}))
    await silent.lose("v1")
    const undone = expect(silent.saves.undo(true)).resolves.toBe("unknown")
    await vi.advanceTimersByTimeAsync(10_000)
    await undone
  })

  it("knows a refused save left nothing", async () => {
    const { saves } = setup()
    await expect(saves.send("v1", () => Promise.reject(refused()))).rejects.toThrow()
    expect(saves.has("v1")).toBe(false)
  })

  it("still knows it was lost once a later try is refused", async () => {
    const { saves, lose } = setup()
    await lose("v1")
    await expect(saves.send("v1", () => Promise.reject(refused()))).rejects.toThrow()
    expect(saves.has("v1")).toBe(true)
  })

  it("holds the next save until the voice is taken back", async () => {
    const { deps, saves, lose } = setup({ v1: { momentId: "m1", onlyVoice: true } })
    let free = () => {}
    deps.saveMoment.mockImplementationOnce(() => new Promise((resolve) => (free = () => resolve("m1"))))
    await lose("v1")
    void saves.undo(false)
    const next = vi.fn(async () => "m1")
    const sending = saves.send("v2", next)
    await vi.advanceTimersByTimeAsync(0)
    expect(next).not.toHaveBeenCalled()
    free()
    await sending
    expect(next).toHaveBeenCalledOnce()
  })
})

describe("saving again after a lost answer", () => {
  it("goes to the moment the lost voice is on, when the voice was removed or replaced", async () => {
    for (const voiceId of [undefined, "v2"]) {
      const { deps, saves, lose } = setup({ v1: { momentId: "m1", onlyVoice: false } })
      await lose("v1")
      const save = vi.fn(async (earlier: string | null) => earlier)
      await expect(saves.send(voiceId, save)).resolves.toBe("m1")
      expect(deps.removeVoiceFile.mock.calls).toEqual([["v1"]])
      expect(saves.has()).toBe(false)
    }
  })

  it("leaves the same voice to its own id, and a voice that never landed to a new moment", async () => {
    const { deps, saves, lose } = setup()
    await lose("v1")
    await expect(saves.send("v1", async (earlier) => earlier)).resolves.toBeNull()
    expect(deps.findVoiceHolder).not.toHaveBeenCalled()
    await lose("v1")
    await expect(later(saves.send("v2", async (earlier) => earlier))).resolves.toBeNull()
  })

  it("finds the lost one when it lands a little later", async () => {
    const { saves, lose, holders } = setup()
    await lose("v1")
    const saving = saves.send("v2", async (earlier) => earlier)
    await vi.advanceTimersByTimeAsync(1000)
    holders.v1 = { momentId: "m1", onlyVoice: true }
    await expect(later(saving)).resolves.toBe("m1")
  })

  it("remembers the moment through a second lost answer, which may have taken the voice off it", async () => {
    const holders: Record<string, VoiceHolder> = { v1: { momentId: "m1", onlyVoice: false } }
    const { saves, lose } = setup(holders)
    await lose("v1")
    await saves.send(undefined, () => Promise.reject(lost())).catch(() => {})
    delete holders.v1
    await expect(saves.send(undefined, async (earlier) => earlier)).resolves.toBe("m1")
  })

  it("starts afresh when that moment was deleted meanwhile", async () => {
    const { saves, lose } = setup({ v1: { momentId: "m1", onlyVoice: false } })
    await lose("v1")
    await saves.send(undefined, () => Promise.reject(refused("moment_not_found"))).catch(() => {})
    await expect(saves.send(undefined, async (earlier) => earlier)).resolves.toBeNull()
  })

  it("saves nothing when it cannot look for the lost one", async () => {
    const { deps, saves, lose } = setup()
    deps.findVoiceHolder.mockRejectedValue(new Error("offline"))
    await lose("v1")
    const save = vi.fn()
    await expect(saves.send("v2", save)).rejects.toThrow("offline")
    expect(save).not.toHaveBeenCalled()
  })
})
