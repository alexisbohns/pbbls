import { afterEach, describe, expect, it, vi } from "vitest"
import { karmaDelta, pebbleToldBy, saveAndAnnounce } from "./moment-karma"

describe("karmaDelta", () => {
  it("is the first completion's karma when there was no pebble", () => {
    expect(karmaDelta(0, 7)).toBe(7)
  })

  it("is the enrichment delta on an existing pebble", () => {
    expect(karmaDelta(7, 9)).toBe(2)
  })

  it("is 0 when an edit earned nothing", () => {
    expect(karmaDelta(9, 9)).toBe(0)
  })

  it("shows nothing when either read failed", () => {
    expect(karmaDelta(null, 9)).toBe(0)
    expect(karmaDelta(7, null)).toBe(0)
  })
})

describe("pebbleToldBy", () => {
  const pebble = { id: "p1", positiveness: 1, intensity: 2 } as const
  const moments = [{ id: "m1", pebble }]
  const voice = { id: "v1", storage_path: "u/v1/voice.m4a", duration_ms: 5000 }

  it("finds the pebble that words or a voice are added to, whatever the case of the id", () => {
    expect(pebbleToldBy({ id: "M1", description: "words" }, moments)).toBe(pebble)
    expect(pebbleToldBy({ id: "m1", voice }, moments)).toBe(pebble)
  })

  it("has nothing to say of a save that cannot earn", () => {
    expect(pebbleToldBy({ id: "m1", name: "Swim", description: "  " }, moments)).toBeNull()
    expect(pebbleToldBy({ id: "m1", remove_voice: true }, moments)).toBeNull()
  })

  it("has nothing to say of a new moment, or of one without a pebble", () => {
    expect(pebbleToldBy({ description: "words" }, moments)).toBeNull()
    expect(pebbleToldBy({ id: "m2", description: "words" }, [{ id: "m2", pebble: null }])).toBeNull()
  })

  it("stays quiet on a high-distress pebble", () => {
    const quiet = [{ id: "m1", pebble: { id: "p1", positiveness: -1, intensity: 3 } as const }]
    expect(pebbleToldBy({ id: "m1", description: "words" }, quiet)).toBeNull()
  })
})

describe("saveAndAnnounce", () => {
  const save = () => Promise.resolve("moment-1")
  const never = () => new Promise<number | null>(() => {})
  afterEach(() => vi.useRealTimers())

  it("announces what a pebble told later earned", async () => {
    const read = vi.fn().mockResolvedValueOnce(4).mockResolvedValueOnce(5)
    const announce = vi.fn()
    expect(await saveAndAnnounce(read, save, announce)).toBe("moment-1")
    await vi.waitFor(() => expect(announce).toHaveBeenCalledExactlyOnceWith(1))
  })

  it("says nothing when the save earned nothing, or a read failed", async () => {
    const announce = vi.fn()
    await saveAndAnnounce(() => Promise.resolve(5), save, announce)
    await saveAndAnnounce(vi.fn().mockResolvedValueOnce(4).mockResolvedValueOnce(null), save, announce)
    await saveAndAnnounce(() => Promise.reject(new Error("offline")), save, announce)
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(announce).not.toHaveBeenCalled()
  })

  it("saves even when the read before it never answers", async () => {
    vi.useFakeTimers()
    const saved = saveAndAnnounce(never, save, vi.fn())
    await vi.advanceTimersByTimeAsync(2000)
    expect(await saved).toBe("moment-1")
  })

  it("does not hold a save that worked for the read after it", async () => {
    const read = vi.fn().mockResolvedValueOnce(4).mockImplementationOnce(never)
    expect(await saveAndAnnounce(read, save, vi.fn())).toBe("moment-1")
  })

  it("lets a failed save through, and announces nothing", async () => {
    const announce = vi.fn()
    await expect(saveAndAnnounce(() => Promise.resolve(4), () => Promise.reject(new Error("no")), announce)).rejects.toThrow("no")
    expect(announce).not.toHaveBeenCalled()
  })
})
