import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from "vitest"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { startBatch } from "./batch"
import { createPhotoKeeper } from "./batch-keeper"
import type { KeepDeps } from "./keep-photo"

const MS = 1000
const lost = () => new MomentWriteError("save_moment", { message: "TypeError: Failed to fetch" })
const refused = (code = "P0001") => new MomentWriteError("save_moment", { message: "no", code })
const snapOf = (id: string): PebbleSnap => ({ id, storage_path: `u/${id}`, sort_order: 0 })

type Fakes = { [K in Exclude<keyof KeepDeps, "findMomentByVoice">]: Mock<KeepDeps[K]> }
function setUp(over: Partial<Fakes> = {}) {
  const deps: Fakes = {
    uploadSnap: vi.fn<KeepDeps["uploadSnap"]>(async (_, id) => snapOf(id)),
    saveMoment: vi.fn<KeepDeps["saveMoment"]>(async () => "MOMENT-1"),
    findMomentBySnap: vi.fn<KeepDeps["findMomentBySnap"]>(async () => null),
    removeSnapFiles: vi.fn<KeepDeps["removeSnapFiles"]>(async () => {}),
    ...over,
  }
  const [item] = startBatch([new File(["x"], "x.jpg")], new Date("2026-12-27T09:00:00.500Z"))
  return { deps, item, keeper: createPhotoKeeper(deps, MS) }
}

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

describe("keeping one photo of a batch", () => {
  it("uploads, then saves a moment with its photo and date alone", async () => {
    const { deps, item, keeper } = setUp()
    await expect(keeper.keep(item)).resolves.toBe("moment-1")
    expect(deps.uploadSnap).toHaveBeenCalledExactlyOnceWith(item.file, item.snapId)
    expect(deps.saveMoment.mock.calls).toEqual([
      [{ happened_at: "2026-12-27T09:00:00Z", snaps: [{ id: item.snapId, storage_path: `u/${item.snapId}`, sort_order: 0 }] }],
    ])
  })

  it("counts it kept when the answer was lost and a read finds it", async () => {
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(async () => Promise.reject(lost())), findMomentBySnap: vi.fn(async () => "m1") })
    await expect(keeper.keep(item)).resolves.toBe("m1")
    expect(deps.findMomentBySnap).toHaveBeenCalledExactlyOnceWith(item.snapId)
  })

  it.each([
    ["finds nothing", async () => null],
    ["fails", async () => Promise.reject(new Error("offline"))],
  ])("fails when that read %s", async (_, find) => {
    const { item, keeper } = setUp({ saveMoment: vi.fn(async () => Promise.reject(lost())), findMomentBySnap: vi.fn(find) })
    await expect(keeper.keep(item)).rejects.toThrow("Failed to fetch")
  })

  it("does not ask after a refusal", async () => {
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(async () => Promise.reject(refused())) })
    await expect(keeper.keep(item)).rejects.toThrow("no")
    expect(deps.findMomentBySnap).not.toHaveBeenCalled()
  })

  it("makes one moment when the answer and the read are lost, then Retry", async () => {
    const moments = new Map<string, string>()
    let online = false
    const { deps, item, keeper } = setUp({
      saveMoment: vi.fn(async (payload) => {
        const snapId = payload.snaps?.[0]?.id
        if (snapId && moments.has(snapId)) throw refused("23505")
        if (snapId) moments.set(snapId, `m${moments.size + 1}`)
        if (!online) throw lost()
        return payload.id ?? "m1"
      }),
      findMomentBySnap: vi.fn(async (id) => {
        if (!online) throw new Error("offline")
        return moments.get(id) ?? null
      }),
    })
    await expect(keeper.keep(item)).rejects.toThrow()
    online = true
    await expect(keeper.keep(item)).resolves.toBe("m1")
    expect(moments.size).toBe(1)
    // The photo was there already, and nothing was written over the moment.
    expect(deps.uploadSnap).toHaveBeenCalledTimes(1)
    expect(deps.saveMoment.mock.calls.every(([payload]) => payload.id === undefined)).toBe(true)
  })

  it("writes nothing more when a save given up on is refused after Retry kept the photo", async () => {
    let refuseFirst: () => void = () => {}
    const saveMoment = vi
      .fn<KeepDeps["saveMoment"]>(async () => "m1")
      .mockImplementationOnce(() => new Promise((_, reject) => (refuseFirst = () => reject(refused("23505")))))
    const { deps, item, keeper } = setUp({ saveMoment })
    const first = keeper.keep(item).catch(() => {})
    await vi.advanceTimersByTimeAsync(MS)
    await first
    await expect(keeper.keep(item)).resolves.toBe("m1")
    // The photo has a name by now: an empty one must not land over it.
    deps.findMomentBySnap.mockResolvedValue("m1")
    refuseFirst()
    await vi.runAllTimersAsync()
    expect(saveMoment).toHaveBeenCalledTimes(2)
  })

  it("gives up on a stalled upload, and on a stalled save", async () => {
    const stalled = setUp({ uploadSnap: vi.fn(() => new Promise<PebbleSnap>(() => {})) })
    const upload = stalled.keeper.keep(stalled.item).catch((err: unknown) => err)
    await vi.advanceTimersByTimeAsync(MS)
    expect(await upload).toBeInstanceOf(Error)

    const { item, keeper, deps } = setUp({ saveMoment: vi.fn(() => new Promise<string>(() => {})), findMomentBySnap: vi.fn(async () => "m1") })
    const save = keeper.keep(item)
    await vi.advanceTimersByTimeAsync(MS)
    await expect(save).resolves.toBe("m1")
    expect(deps.removeSnapFiles).not.toHaveBeenCalled()
  })
})

describe("the files of a photo that was not kept", () => {
  it("stay for Retry, and go when the person leaves", async () => {
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(async () => Promise.reject(refused())) })
    await keeper.keep(item).catch(() => {})
    expect(deps.removeSnapFiles).not.toHaveBeenCalled()
    keeper.leave()
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).toHaveBeenCalledExactlyOnceWith([`u/${item.snapId}`])
  })

  it("stay when a moment holds them after all", async () => {
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(async () => Promise.reject(lost())) })
    await keeper.keep(item).catch(() => {})
    deps.findMomentBySnap.mockResolvedValue("m1")
    keeper.leave()
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).not.toHaveBeenCalled()
  })

  it("go when one under way fails after leaving, and stay when it is kept", async () => {
    let answer: (kept: boolean) => void = () => {}
    const save = () =>
      new Promise<string>((resolve, reject) => {
        answer = (kept) => (kept ? resolve("m1") : reject(refused()))
      })
    for (const kept of [false, true]) {
      const { deps, item, keeper } = setUp({ saveMoment: vi.fn(save) })
      const going = keeper.keep(item).catch(() => {})
      await vi.advanceTimersByTimeAsync(0)
      keeper.leave()
      answer(kept)
      await going
      await vi.runAllTimersAsync()
      expect(deps.removeSnapFiles).toHaveBeenCalledTimes(kept ? 0 : 1)
    }
  })

  it("stay when a save given up on lands after leaving", async () => {
    let land: () => void = () => {}
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(() => new Promise<string>((resolve) => (land = () => resolve("m1")))) })
    const going = keeper.keep(item).catch(() => {})
    await vi.advanceTimersByTimeAsync(MS)
    await going
    keeper.leave()
    await vi.runAllTimersAsync()
    land()
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).not.toHaveBeenCalled()
  })

  it("stay too when that photo's first upload was given up on, and landed", async () => {
    const lands: ((snap: PebbleSnap) => void)[] = []
    const { deps, item, keeper } = setUp({
      uploadSnap: vi.fn(() => new Promise<PebbleSnap>((resolve) => lands.push(resolve))),
      saveMoment: vi.fn(() => new Promise<string>(() => {})),
    })
    const first = keeper.keep(item).catch(() => {})
    await vi.advanceTimersByTimeAsync(MS)
    await first
    lands[0](snapOf(item.snapId))
    const second = keeper.keep(item).catch(() => {})
    lands[1](snapOf(item.snapId))
    await vi.advanceTimersByTimeAsync(MS)
    await second
    keeper.leave()
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).not.toHaveBeenCalled()
  })

  it("go when that save has been refused since, and no moment has them", async () => {
    let refuse: () => void = () => {}
    const { deps, item, keeper } = setUp({ saveMoment: vi.fn(() => new Promise<string>((_, reject) => (refuse = () => reject(refused())))) })
    const going = keeper.keep(item).catch(() => {})
    await vi.advanceTimersByTimeAsync(MS)
    await going
    refuse()
    await vi.advanceTimersByTimeAsync(0)
    keeper.leave()
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).toHaveBeenCalledExactlyOnceWith([`u/${item.snapId}`])
  })

  it("go when the upload lands after both its time and the person", async () => {
    let land: (snap: PebbleSnap) => void = () => {}
    const { deps, item, keeper } = setUp({ uploadSnap: vi.fn(() => new Promise<PebbleSnap>((resolve) => (land = resolve))) })
    const going = keeper.keep(item).catch(() => {})
    await vi.advanceTimersByTimeAsync(MS)
    await going
    keeper.leave()
    land(snapOf(item.snapId))
    await vi.runAllTimersAsync()
    expect(deps.removeSnapFiles).toHaveBeenCalledExactlyOnceWith([`u/${item.snapId}`])
  })
})
