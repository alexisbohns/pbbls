import { describe, expect, it, vi } from "vitest"
import { singleFlight } from "./single-flight"

describe("singleFlight", () => {
  it("runs one save for two presses in the same tick", async () => {
    let settle: (id: string) => void = () => {}
    const save = vi.fn(() => new Promise<string>((resolve) => (settle = resolve)))
    const once = singleFlight(save)
    const first = once()
    const second = once()
    expect(second).toBe(first)
    settle("id")
    await expect(second).resolves.toBe("id")
    expect(save).toHaveBeenCalledTimes(1)
  })

  it("accepts a new call once the previous one settled, failed or not", async () => {
    const save = vi.fn(async (n: number) => {
      if (n === 1) throw new Error("offline")
      return n
    })
    const once = singleFlight(save)
    await expect(once(1)).rejects.toThrow("offline")
    await expect(once(2)).resolves.toBe(2)
    await expect(once(3)).resolves.toBe(3)
    expect(save).toHaveBeenCalledTimes(3)
  })
})
