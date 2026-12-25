import { describe, expect, it, vi } from "vitest"
import { createPendingPeopleSaver } from "./pending-people"

function deferred() {
  let resolve: () => void = () => {}
  let reject: (e: Error) => void = () => {}
  const promise = new Promise<void>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

describe("createPendingPeopleSaver", () => {
  it("writes once on restore, however often it is asked", async () => {
    const saver = createPendingPeopleSaver()
    const write = vi.fn(async () => {})
    await saver.saveOnRestore(write)
    expect(saver.saveOnRestore(write)).toBeNull()
    expect(write).toHaveBeenCalledTimes(1)
  })

  it("waits for a write in flight instead of starting a second", async () => {
    const saver = createPendingPeopleSaver()
    const gate = deferred()
    const write = vi.fn(() => gate.promise)
    void saver.saveOnRestore(write)
    let done = false
    const submit = saver.saveBeforeCompleting(write).then(() => {
      done = true
    })
    await Promise.resolve()
    expect(done).toBe(false)
    gate.resolve()
    await submit
    expect(write).toHaveBeenCalledTimes(1)
  })

  it("tries again before completing when the restore's write failed", async () => {
    const saver = createPendingPeopleSaver()
    const write = vi.fn<() => Promise<void>>().mockRejectedValueOnce(new Error("offline")).mockResolvedValue()
    await expect(saver.saveOnRestore(write)).rejects.toThrow("offline")
    await saver.saveBeforeCompleting(write)
    await saver.saveBeforeCompleting(write)
    expect(write).toHaveBeenCalledTimes(2)
  })

  it("rejects while the people are still unsaved, and tries again next time", async () => {
    const saver = createPendingPeopleSaver()
    const write = vi.fn<() => Promise<void>>().mockRejectedValue(new Error("offline"))
    await expect(saver.saveOnRestore(write)).rejects.toThrow("offline")
    await expect(saver.saveBeforeCompleting(write)).rejects.toThrow("offline")
    await expect(saver.saveBeforeCompleting(write)).rejects.toThrow("offline")
    expect(write).toHaveBeenCalledTimes(3)
  })

  it("never runs two writes at once when the one in flight fails", async () => {
    const saver = createPendingPeopleSaver()
    const gates = [deferred(), deferred()]
    let running = 0
    let calls = 0
    const write = async () => {
      running += 1
      expect(running).toBe(1)
      try {
        await gates[calls++].promise
      } finally {
        running -= 1
      }
    }
    const first = saver.saveOnRestore(write)?.catch(() => {})
    const a = saver.saveBeforeCompleting(write)
    const b = saver.saveBeforeCompleting(write)
    gates[0].reject(new Error("offline"))
    await first
    gates[1].resolve()
    await Promise.all([a, b])
    expect(calls).toBe(2)
  })

  it("writes on completing when the restore never ran", async () => {
    const write = vi.fn(async () => {})
    await createPendingPeopleSaver().saveBeforeCompleting(write)
    expect(write).toHaveBeenCalledTimes(1)
  })
})
