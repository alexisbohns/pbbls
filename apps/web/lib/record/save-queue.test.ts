import { describe, expect, it, vi } from "vitest"
import { createSaveQueue } from "./save-queue"

/** A save answered by hand, one call at a time. */
function heldSave() {
  const calls: { text: string; ok: () => void; fail: () => void }[] = []
  const save = vi.fn(
    (text: string) =>
      new Promise<void>((resolve, reject) => {
        calls.push({ text, ok: resolve, fail: () => reject(new Error("offline")) })
      }),
  )
  return { save, calls, sent: () => calls.map((c) => c.text) }
}
const settle = () => new Promise((resolve) => setTimeout(resolve, 0))

describe("createSaveQueue", () => {
  it("flush waits for the text typed last, then resolves true", async () => {
    const { save, calls, sent } = heldSave()
    const queue = createSaveQueue(save)
    queue.edit("Le ca")
    const first = queue.flush()
    queue.edit("Le canal")
    const done = vi.fn()
    const last = queue.flush().then((ok) => {
      done()
      return ok
    })
    calls[0].ok()
    await settle()
    expect(done).not.toHaveBeenCalled()
    calls[1].ok()
    await expect(last).resolves.toBe(true)
    await expect(first).resolves.toBe(true)
    expect(sent()).toEqual(["Le ca", "Le canal"])
  })

  it("flush resolves false and keeps the draft when the save fails", async () => {
    const { save, calls, sent } = heldSave()
    const queue = createSaveQueue(save)
    queue.edit("Le canal")
    const failed = queue.flush()
    calls[0].fail()
    await expect(failed).resolves.toBe(false)
    const again = queue.flush()
    calls[1].ok()
    await expect(again).resolves.toBe(true)
    expect(sent()).toEqual(["Le canal", "Le canal"])
  })

  it("never sends an older text after a newer one", async () => {
    const { save, calls, sent } = heldSave()
    const queue = createSaveQueue(save)
    queue.edit("a")
    const flushed = queue.flush()
    queue.edit("ab")
    queue.edit("abc")
    // One at a time: the second waits for the first, whose failure does not bring "a" back.
    expect(sent()).toEqual(["a"])
    calls[0].fail()
    await settle()
    expect(sent()).toEqual(["a", "abc"])
    calls[1].ok()
    await expect(flushed).resolves.toBe(true)
    await queue.flush()
    expect(sent()).toEqual(["a", "abc"])
  })

  it("sends nothing when nothing was typed, and starts at once when something was", async () => {
    const { save } = heldSave()
    const queue = createSaveQueue(save)
    await expect(queue.flush()).resolves.toBe(true)
    expect(save).not.toHaveBeenCalled()
    queue.edit("a")
    void queue.flush()
    // The page may be on its way out: no tick is lost before the request.
    expect(save).toHaveBeenCalledTimes(1)
  })

  it("takes a new text typed the moment a flush ends", async () => {
    const { save, calls, sent } = heldSave()
    const queue = createSaveQueue(save)
    queue.edit("a")
    const next = queue.flush().then(() => {
      queue.edit("b")
      return queue.flush()
    })
    calls[0].ok()
    await settle()
    expect(sent()).toEqual(["a", "b"])
    calls[1].ok()
    await expect(next).resolves.toBe(true)
  })
})
