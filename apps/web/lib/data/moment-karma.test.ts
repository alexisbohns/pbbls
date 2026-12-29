import { describe, expect, it, vi } from "vitest"
import { karmaDelta, saveAndMeasure } from "./moment-karma"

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

describe("saveAndMeasure", () => {
  const pebble = { id: "p1", positiveness: 1, intensity: 2 } as const
  const save = () => Promise.resolve("moment-1")

  it("measures what a pebble told later earned", async () => {
    const read = vi.fn().mockResolvedValueOnce(4).mockResolvedValueOnce(5)
    expect(await saveAndMeasure(pebble, read, save)).toEqual({ id: "moment-1", earned: 1 })
    expect(read).toHaveBeenCalledWith("p1")
  })

  it("is 0 when the save earned nothing, or a read failed", async () => {
    expect((await saveAndMeasure(pebble, () => Promise.resolve(5), save)).earned).toBe(0)
    const failing = vi.fn().mockResolvedValueOnce(4).mockResolvedValueOnce(null)
    expect((await saveAndMeasure(pebble, failing, save)).earned).toBe(0)
  })

  it("reads nothing for a moment without a pebble", async () => {
    const read = vi.fn()
    expect(await saveAndMeasure(null, read, save)).toEqual({ id: "moment-1", earned: 0 })
    expect(read).not.toHaveBeenCalled()
  })

  it("stays quiet on a high-distress pebble", async () => {
    const read = vi.fn()
    expect((await saveAndMeasure({ id: "p1", positiveness: -1, intensity: 3 }, read, save)).earned).toBe(0)
    expect(read).not.toHaveBeenCalled()
  })

  it("lets a failed save through", async () => {
    await expect(saveAndMeasure(pebble, () => Promise.resolve(4), () => Promise.reject(new Error("no")))).rejects.toThrow("no")
  })
})
