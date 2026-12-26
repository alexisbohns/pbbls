import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { PebbleSnap } from "@/lib/types"
import { createTimedUpload } from "./timed-upload"

const SNAP: PebbleSnap = { id: "s1", storage_path: "u/s1", sort_order: 0 }

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

function stalled() {
  let land: (snap: PebbleSnap) => void = () => {}
  let fail: (err: Error) => void = () => {}
  const upload = () =>
    new Promise<PebbleSnap>((resolve, reject) => {
      land = resolve
      fail = reject
    })
  return { upload, land: () => land(SNAP), fail: () => fail(new Error("offline")) }
}

/** An upload that has gone past its time. */
async function timedOut() {
  const remove = vi.fn()
  const timed = createTimedUpload(1000)
  const first = stalled()
  const outcome = timed.run("s1", first.upload, remove).catch((err: unknown) => err)
  await vi.advanceTimersByTimeAsync(1000)
  expect(await outcome).toBeInstanceOf(Error)
  return { timed, first, remove }
}

describe("createTimedUpload", () => {
  it("hands over an upload that lands in time, and never touches its files", async () => {
    const remove = vi.fn()
    const timed = createTimedUpload(1000)
    await expect(timed.run("s1", async () => SNAP, remove)).resolves.toBe(SNAP)
    timed.letGo()
    await vi.runAllTimersAsync()
    expect(remove).not.toHaveBeenCalled()
  })

  it("keeps the files of a late one while Retry can still use them", async () => {
    const { timed, first, remove } = await timedOut()
    first.land()
    await vi.runAllTimersAsync()
    expect(remove).not.toHaveBeenCalled()
    // The same id writes the same files.
    await expect(timed.run("s1", async () => SNAP, remove)).resolves.toBe(SNAP)
    expect(remove).not.toHaveBeenCalled()
  })

  it("removes the files of one that landed late, on Discard", async () => {
    const { timed, first, remove } = await timedOut()
    first.land()
    await vi.runAllTimersAsync()
    timed.letGo()
    expect(remove).toHaveBeenCalledExactlyOnceWith(SNAP)
  })

  it("removes the files of one that lands after Discard, even with another photo picked", async () => {
    const { timed, first, remove } = await timedOut()
    timed.letGo()
    void timed.run("s2", stalled().upload, vi.fn()).catch(() => {})
    first.land()
    await vi.advanceTimersByTimeAsync(0)
    expect(remove).toHaveBeenCalledExactlyOnceWith(SNAP)
  })

  it("has nothing to remove when the late one fails", async () => {
    const { timed, first, remove } = await timedOut()
    first.fail()
    await vi.runAllTimersAsync()
    timed.letGo()
    expect(remove).not.toHaveBeenCalled()
  })
})
