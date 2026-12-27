import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { SaveMomentPayload } from "@/lib/data/moment-payloads"
import { backFrom, batchCounts, createBatch, type BatchDeps } from "./batch-run"

const NOW = new Date("2026-12-27T09:00:00Z")
const lost = () => new MomentWriteError("save_moment", { message: "TypeError: Failed to fetch" })

/** A server where chosen photos do not upload and chosen names do not save. */
function setUp(count = 3) {
  const world = { blocked: new Set<string>(), textsFail: false, moments: new Map<string, SaveMomentPayload>() }
  const edits: SaveMomentPayload[] = []
  const deps = {
    uploadSnap: vi.fn<BatchDeps["uploadSnap"]>(async (file, id) => {
      if (world.blocked.has(file.name)) throw new Error("offline")
      return { id, storage_path: `u/${id}`, sort_order: 0 }
    }),
    saveMoment: vi.fn<BatchDeps["saveMoment"]>(async (payload) => {
      if (payload.id) {
        edits.push(payload)
        if (world.textsFail) throw lost()
        return payload.id
      }
      const id = `m${world.moments.size + 1}`
      world.moments.set(id, payload)
      return id
    }),
    findMomentBySnap: vi.fn<BatchDeps["findMomentBySnap"]>(async () => null),
    removeSnapFiles: vi.fn<BatchDeps["removeSnapFiles"]>(async () => {}),
    reload: vi.fn<BatchDeps["reload"]>(async () => {}),
    checkAchievements: vi.fn<BatchDeps["checkAchievements"]>(),
    onTextsLost: vi.fn<BatchDeps["onTextsLost"]>(),
  }
  const files = Array.from({ length: count }, (_, i) => new File([`${i}`], `p${i}`))
  const batch = createBatch(files, NOW)
  batch.connect(deps)
  batch.arrived()
  const settle = () => vi.runAllTimersAsync()
  const kept = async () => {
    batch.dated(new Map())
    batch.keepAll()
    await settle()
  }
  return { world, edits, deps, batch, settle, kept }
}

beforeEach(() => {
  vi.useFakeTimers()
  vi.spyOn(console, "error").mockImplementation(() => {})
})
afterEach(() => {
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe("keeping the batch", () => {
  it("waits for the dates", async () => {
    const { batch, deps, settle } = setUp()
    batch.keepAll()
    await settle()
    expect(batch.view().phase).toBe("board")
    expect(deps.uploadSnap).not.toHaveBeenCalled()
  })

  it("keeps each photo once, however many presses", async () => {
    const { batch, world, deps, kept } = setUp()
    batch.dated(new Map())
    batch.keepAll()
    batch.keepAll()
    expect(batch.view()).toMatchObject({ phase: "keeping", uploading: true })
    await kept()
    expect(world.moments.size).toBe(3)
    expect(deps.uploadSnap).toHaveBeenCalledTimes(3)
    expect(batch.view()).toMatchObject({ phase: "naming", uploading: false })
  })

  it("reads the store again once, when the run ends", async () => {
    const { deps, kept } = setUp(6)
    await kept()
    expect(deps.reload).toHaveBeenCalledTimes(1)
  })

  it("keeps a photo kept when that read fails", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const { batch, deps, kept } = setUp()
    deps.reload.mockRejectedValue(new Error("offline"))
    await kept()
    expect(batchCounts(batch.view())).toMatchObject({ kept: 3, failed: 0 })
  })

  it("names only those kept", async () => {
    const { batch, world, kept } = setUp()
    world.blocked.add("p1")
    await kept()
    const { items, naming } = batch.view()
    expect(naming).toEqual({ snapIds: [items[0].snapId, items[2].snapId], at: 0 })
  })

  it("goes to the summary when none was kept, with nothing to celebrate or read", async () => {
    const { batch, world, deps, kept } = setUp(2)
    world.blocked.add("p0").add("p1")
    await kept()
    expect(batch.view()).toMatchObject({ phase: "summary", naming: null })
    expect(batchCounts(batch.view())).toEqual({ kept: 0, failed: 2, unnamed: 0, unsaved: 0 })
    expect(deps.checkAchievements).not.toHaveBeenCalled()
    expect(deps.reload).not.toHaveBeenCalled()
  })
})

describe("naming", () => {
  it("saves the fields typed, without the photo or the date, and moves on at once", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: " Café, tôt " })
    batch.next()
    expect(batch.view()).toMatchObject({ naming: { at: 1 }, draft: { name: "", description: "" }, savingTexts: true })
    batch.edit({ description: "Au bord du canal" })
    batch.next()
    await settle()
    expect(edits).toEqual([
      { id: "m1", name: "Café, tôt" },
      { id: "m2", description: "Au bord du canal" },
    ])
    expect(batch.view().savingTexts).toBe(false)
  })

  it("sends nothing for an empty or a skipped photo", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "   " })
    batch.next()
    batch.edit({ name: "Le canal" })
    batch.skip()
    batch.next()
    await settle()
    expect(edits).toEqual([])
    expect(batch.view().phase).toBe("summary")
    expect(batchCounts(batch.view()).unnamed).toBe(3)
  })

  it("holds a name to its limit", async () => {
    const { batch, kept } = setUp()
    await kept()
    batch.edit({ name: "a".repeat(500) })
    expect(batch.view().draft.name.length).toBeLessThan(500)
  })

  it("saves the current photo's text on Finish later", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "Le canal" })
    batch.finishLater()
    await settle()
    expect(edits).toEqual([{ id: "m1", name: "Le canal" }])
    expect(batch.view().phase).toBe("summary")
  })

  it("comes back to the unnamed ones alone, with the words they have", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "Un" })
    batch.next()
    batch.edit({ description: "des mots" })
    batch.finishLater()
    await settle()
    batch.nameOthers()
    const { items, naming, draft } = batch.view()
    expect(naming).toEqual({ snapIds: [items[1].snapId, items[2].snapId], at: 0 })
    expect(draft).toEqual({ name: "", description: "des mots" })
    batch.edit({ name: "Deux" })
    batch.next()
    await settle()
    expect(edits.at(-1)).toEqual({ id: "m2", name: "Deux" })
  })

  it("reads the store again once after naming, and not when nothing was saved", async () => {
    const { batch, deps, settle, kept } = setUp()
    await kept()
    batch.finishLater()
    await settle()
    expect(deps.reload).toHaveBeenCalledTimes(1)
    batch.nameOthers()
    for (const name of ["Un", "Deux", "Trois"]) {
      batch.edit({ name })
      batch.next()
    }
    await settle()
    expect(deps.reload).toHaveBeenCalledTimes(2)
  })

  it("checks achievements once, when the summary first shows", async () => {
    const { batch, deps, kept } = setUp()
    await kept()
    expect(deps.checkAchievements).not.toHaveBeenCalled()
    batch.finishLater()
    batch.nameOthers()
    batch.finishLater()
    expect(deps.checkAchievements).toHaveBeenCalledTimes(1)
  })
})

describe("Retry on the summary", () => {
  it("keeps the failed photo alone, under its own id", async () => {
    const { batch, world, deps, settle, kept } = setUp()
    world.blocked.add("p1")
    await kept()
    batch.finishLater()
    expect(batchCounts(batch.view())).toMatchObject({ kept: 2, failed: 1 })
    world.blocked.clear()
    deps.uploadSnap.mockClear()
    deps.reload.mockClear()
    batch.retry()
    batch.retry()
    expect(batch.view()).toMatchObject({ retrying: true, uploading: true, phase: "summary" })
    // Still said while it runs.
    expect(batchCounts(batch.view()).failed).toBe(1)
    await settle()
    expect(deps.uploadSnap.mock.calls.map(([, id]) => id)).toEqual([batch.view().items[1].snapId])
    expect(batchCounts(batch.view())).toEqual({ kept: 3, failed: 0, unnamed: 3, unsaved: 0 })
    expect(batch.view()).toMatchObject({ retrying: false, uploading: false })
    expect(deps.reload).toHaveBeenCalledTimes(1)
  })

  it("celebrates once something is kept at last", async () => {
    const { batch, world, deps, settle, kept } = setUp(2)
    world.blocked.add("p0").add("p1")
    await kept()
    world.blocked.clear()
    batch.retry()
    await settle()
    expect(deps.checkAchievements).toHaveBeenCalledTimes(1)
  })

  it("holds a text whose save failed, and sends it again", async () => {
    const { batch, world, edits, settle, kept } = setUp()
    await kept()
    world.textsFail = true
    batch.edit({ name: "Le canal" })
    batch.finishLater()
    await settle()
    expect(batchCounts(batch.view())).toEqual({ kept: 3, failed: 0, unnamed: 2, unsaved: 1 })
    expect(batch.view().texts[batch.view().items[0].snapId].name).toBe("Le canal")
    world.textsFail = false
    batch.retry()
    // No photo is on its way: leaving need not ask.
    expect(batch.view()).toMatchObject({ retrying: true, uploading: false })
    await settle()
    expect(edits).toEqual([{ id: "m1", name: "Le canal" }, { id: "m1", name: "Le canal" }])
    expect(batchCounts(batch.view()).unsaved).toBe(0)
  })
})

describe("a text on screen when the page goes", () => {
  it("is saved when the page is left while naming", async () => {
    const { batch, edits, deps, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "Le canal" })
    void batch.leave()
    void batch.leave()
    await settle()
    expect(edits).toEqual([{ id: "m1", name: "Le canal" }])
    expect(deps.onTextsLost).not.toHaveBeenCalled()
    expect(deps.reload).toHaveBeenCalledTimes(2)
  })

  it("is saved while the page is hidden, without moving on, and only once", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "Le canal" })
    batch.saveDraft()
    batch.saveDraft()
    await settle()
    expect(batch.view()).toMatchObject({ phase: "naming", naming: { at: 0 }, draft: { name: "Le canal" } })
    batch.next()
    await settle()
    expect(edits).toEqual([{ id: "m1", name: "Le canal" }])
  })

  it("is taken back by Skip", async () => {
    const { batch, edits, settle, kept } = setUp()
    await kept()
    batch.edit({ name: "Le canal" })
    batch.saveDraft()
    batch.skip()
    await settle()
    expect(edits).toEqual([{ id: "m1", name: "Le canal" }, { id: "m1", name: "" }])
    expect(batch.view().naming?.at).toBe(1)
    expect(batchCounts(batch.view()).unnamed).toBe(3)
  })

  it("goes with an earlier one that failed and that no page has told", async () => {
    const { batch, world, edits, deps, settle, kept } = setUp()
    await kept()
    world.textsFail = true
    batch.edit({ name: "Un" })
    batch.next()
    await settle()
    batch.edit({ name: "Deux" })
    void batch.leave()
    await settle()
    expect(edits.map((edit) => edit.name)).toEqual(["Un", "Deux", "Un"])
    expect(deps.onTextsLost).toHaveBeenCalledTimes(1)
  })
})

describe("a text save that stalls", () => {
  it("is unsaved after a minute, and Retry sends it again even if it landed since", async () => {
    const { batch, deps, settle, kept } = setUp()
    await kept()
    let land: () => void = () => {}
    deps.saveMoment.mockImplementationOnce(() => new Promise((resolve) => (land = () => resolve("m1"))))
    batch.edit({ name: "Un" })
    batch.finishLater()
    await vi.advanceTimersByTimeAsync(59_000)
    expect(batch.view()).toMatchObject({ savingTexts: true, unsaved: [] })
    await vi.advanceTimersByTimeAsync(1_000)
    expect(batch.view().savingTexts).toBe(false)
    expect(batchCounts(batch.view())).toMatchObject({ unsaved: 1, unnamed: 2 })
    land()
    await settle()
    deps.saveMoment.mockClear()
    batch.retry()
    await settle()
    expect(deps.saveMoment.mock.calls).toEqual([[{ id: "m1", name: "Un" }]])
    expect(batchCounts(batch.view()).unsaved).toBe(0)
  })
})

describe("previews and uploads", () => {
  it("lets previews go on only while no photo uploads", async () => {
    const { batch, settle } = setUp()
    const idle = vi.fn()
    void batch.whenIdle().then(idle)
    await settle()
    expect(idle).toHaveBeenCalledTimes(1)
    batch.dated(new Map())
    batch.keepAll()
    void batch.whenIdle().then(() => idle(batch.view().uploading))
    await vi.advanceTimersByTimeAsync(0)
    await settle()
    expect(idle.mock.calls[1]).toEqual([false])
  })
})

describe("leaving", () => {
  it("starts no other photo, lets those under way finish, and reads the store again", async () => {
    const { batch, world, deps, settle } = setUp(6)
    batch.dated(new Map())
    batch.keepAll()
    void batch.leave()
    await settle()
    expect(world.moments.size).toBe(2)
    expect(deps.reload).toHaveBeenCalledTimes(1)
    // The page is on its way out: it must not turn into naming.
    expect(batch.view().phase).toBe("keeping")
  })

  it("says so when a text sent just before is lost, and not when the summary said it", async () => {
    const { batch, world, deps, settle, kept } = setUp()
    await kept()
    world.textsFail = true
    batch.edit({ name: "Un" })
    batch.finishLater()
    void batch.leave()
    await settle()
    expect(deps.onTextsLost).toHaveBeenCalledTimes(1)

    const other = setUp()
    await other.kept()
    other.world.textsFail = true
    other.batch.edit({ name: "Un" })
    other.batch.finishLater()
    await other.settle()
    void other.batch.leave()
    await other.settle()
    expect(other.deps.onTextsLost).not.toHaveBeenCalled()
  })

  it("survives React mounting the page twice", async () => {
    const { batch, world, kept } = setUp()
    void batch.leave()
    batch.arrived()
    await kept()
    expect(world.moments.size).toBe(3)
    expect(batch.view().phase).toBe("naming")
  })
})

describe("Back", () => {
  it("goes to the start page before anything is kept, asks while photos upload, then sums up, then leaves", () => {
    expect(backFrom({ phase: "board", uploading: false })).toBe("start")
    expect(backFrom({ phase: "keeping", uploading: true })).toBe("ask")
    expect(backFrom({ phase: "naming", uploading: false })).toBe("summary")
    expect(backFrom({ phase: "naming", uploading: true })).toBe("summary")
    expect(backFrom({ phase: "summary", uploading: true })).toBe("ask")
    expect(backFrom({ phase: "summary", uploading: false })).toBe("leave")
  })
})
