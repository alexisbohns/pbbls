import { describe, expect, it, vi } from "vitest"
import {
  BATCH_MAX,
  announcedKept,
  batchDoneHref,
  byDay,
  dateBatch,
  keepBatch,
  pickedPhotos,
  readPhotos,
  startBatch,
  takeBatch,
  type BatchItem,
} from "./batch"

const NOW = new Date("2026-12-27T09:00:00Z")
const photo = (name: string) => new File([name], name, { type: "image/jpeg" })
const photos = (count: number) => Array.from({ length: count }, (_, i) => photo(`p${i}`))
const items = (count: number) => startBatch(photos(count), NOW)
const names = (list: readonly BatchItem[]) => list.map((item) => item.file.name)

/** Dates given by file name; a missing one has none. */
const datedBy = (list: readonly BatchItem[], dates: Record<string, string>) =>
  dateBatch(list, new Map(list.map((item) => [item.snapId, dates[item.file.name] ? new Date(dates[item.file.name]) : null])))

describe("what was picked", () => {
  it("takes the first twenty and counts the others", () => {
    const files = photos(25)
    expect(takeBatch(files)).toEqual({ taken: files.slice(0, BATCH_MAX), left: 5 })
    expect(takeBatch(files.slice(0, 20)).left).toBe(0)
  })

  it("is one photo's page for one, the batch from two, nothing for none", () => {
    const [a, b] = photos(2)
    expect(pickedPhotos([])).toBeNull()
    expect(pickedPhotos([a])).toEqual({ one: a })
    expect(pickedPhotos([a, b])).toEqual({ several: [a, b] })
  })

  it("gives each photo an id of its own, in lower case", () => {
    const ids = items(3).map((item) => item.snapId)
    expect(new Set(ids).size).toBe(3)
    expect(ids).toEqual(ids.map((id) => id.toLowerCase()))
  })
})

describe("dates", () => {
  it("dates a photo without a date now, and says so", () => {
    const [with_, without] = datedBy(items(2), { p0: "2026-12-19T09:08:00Z" })
    expect(with_).toMatchObject({ happenedAt: "2026-12-19T09:08:00.000Z", fromPhoto: true })
    expect(without).toMatchObject({ happenedAt: NOW.toISOString(), fromPhoto: false })
  })

  it("puts photos oldest first, and in the order picked at the same time", () => {
    const list = datedBy(items(4), { p1: "2026-12-20T10:00:00Z", p3: "2026-12-19T10:00:00Z" })
    expect(names(list)).toEqual(["p3", "p1", "p0", "p2"])
  })

  it("groups by local day, oldest first", () => {
    // Paris: 23:30Z on the 19th is the 20th.
    const list = datedBy(items(3), {
      p0: "2026-12-19T23:30:00Z",
      p1: "2026-12-19T10:00:00Z",
      p2: "2026-12-20T10:00:00Z",
    })
    expect(byDay(list).map(({ day, items: of }) => [day, names(of)])).toEqual([
      ["2026-12-19", ["p1"]],
      ["2026-12-20", ["p0", "p2"]],
    ])
  })
})

describe("reading the photos", () => {
  it("reads every date first, then makes one preview at a time", async () => {
    const list = items(3)
    const seen: string[] = []
    let making = 0
    let most = 0
    await readPhotos(list, {
      dateOf: async (file) => (seen.push(`date ${file.name}`), NOW),
      previewOf: async (file) => {
        most = Math.max(most, ++making)
        await Promise.resolve()
        making--
        seen.push(`preview ${file.name}`)
        return new Blob()
      },
      onDates: () => seen.push("dated"),
      onPreview: () => {},
      idle: async () => {},
      stopped: () => false,
    })
    expect(seen).toEqual(["date p0", "date p1", "date p2", "dated", "preview p0", "preview p1", "preview p2"])
    expect(most).toBe(1)
  })

  it("draws the previews in the board's order, oldest first", async () => {
    const drawn: string[] = []
    await readPhotos(items(3), {
      dateOf: async (file) => new Date(`2026-12-${{ p0: 23, p1: 20, p2: 21 }[file.name]}T10:00:00Z`),
      previewOf: async (file) => (drawn.push(file.name), new Blob()),
      onDates: () => {},
      onPreview: () => {},
      idle: async () => {},
      stopped: () => false,
    })
    expect(drawn).toEqual(["p1", "p2", "p0"])
  })

  it("goes on past a photo it cannot read", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const list = items(2)
    const onDates = vi.fn()
    const onPreview = vi.fn()
    const broken = (file: File) => {
      if (file.name === "p0") throw new Error("not an image")
    }
    const blob = new Blob()
    await readPhotos(list, {
      dateOf: async (file) => (broken(file), NOW),
      previewOf: async (file) => (broken(file), blob),
      onDates,
      onPreview,
      idle: async () => {},
      stopped: () => false,
    })
    expect([...onDates.mock.calls[0][0].values()]).toEqual([null, NOW])
    expect(onPreview.mock.calls).toEqual([[list[0].snapId, null], [list[1].snapId, blob]])
    vi.restoreAllMocks()
  })

  it("holds the next preview while photos upload", async () => {
    let resume: () => void = () => {}
    const previewOf = vi.fn(async () => new Blob())
    const reading = readPhotos(items(2), {
      dateOf: async () => null,
      previewOf,
      onDates: () => {},
      onPreview: () => {},
      idle: () => new Promise((resolve) => (resume = resolve)),
      stopped: () => false,
    })
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(previewOf).not.toHaveBeenCalled()
    resume()
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(previewOf).toHaveBeenCalledTimes(1)
    resume()
    await reading
    expect(previewOf).toHaveBeenCalledTimes(2)
  })

  it("stops once the page is left", async () => {
    let left = false
    const previewOf = vi.fn(async () => ((left = true), new Blob()))
    const onPreview = vi.fn()
    const list = items(3)
    await readPhotos(list, { dateOf: async () => null, previewOf, onDates: () => {}, onPreview, idle: async () => {}, stopped: () => left })
    expect(previewOf).toHaveBeenCalledTimes(1)
    expect(onPreview).not.toHaveBeenCalled()
  })
})

describe("keepBatch", () => {
  it("never keeps more than two at once", async () => {
    let going = 0
    let most = 0
    await keepBatch(
      items(7),
      async (item) => {
        most = Math.max(most, ++going)
        await new Promise((resolve) => setTimeout(resolve, 1))
        going--
        return item.snapId
      },
      () => {},
    )
    expect(most).toBe(2)
  })

  it("keeps the five others when the third of six fails, in the original order", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const list = items(6)
    const onChange = vi.fn()
    const done = await keepBatch(
      list,
      async (item) => {
        if (item.snapId === list[2].snapId) throw new Error("offline")
        return `moment-${item.file.name}`
      },
      onChange,
    )
    expect(names(done)).toEqual(names(list))
    expect(done.map((item) => item.status)).toEqual(["kept", "kept", "failed", "kept", "kept", "kept"])
    expect(done.map((item) => item.momentId)).toEqual(["moment-p0", "moment-p1", null, "moment-p3", "moment-p4", "moment-p5"])
    const third = onChange.mock.calls.map(([item]) => item).filter((item) => item.snapId === list[2].snapId)
    expect(third.map((item) => item.status)).toEqual(["keeping", "failed"])
    vi.restoreAllMocks()
  })

  it("tries only those not kept again, under the same id", async () => {
    const list = items(3).map((item, i): BatchItem => (i === 1 ? { ...item, status: "failed" } : { ...item, status: "kept", momentId: "m" }))
    const keep = vi.fn(async (item: BatchItem) => `again-${item.snapId}`)
    const done = await keepBatch(list, keep, () => {})
    expect(keep.mock.calls.map(([item]) => item.snapId)).toEqual([list[1].snapId])
    expect(done.map((item) => item.momentId)).toEqual(["m", `again-${list[1].snapId}`, "m"])
  })

  it("starts no other once told to stop, and lets those under way finish", async () => {
    let stopped = false
    const done = await keepBatch(
      items(5),
      async (item) => {
        stopped = true
        return item.snapId
      },
      () => {},
      2,
      () => stopped,
    )
    expect(done.map((item) => item.status)).toEqual(["kept", "waiting", "waiting", "waiting", "waiting"])
  })
})

describe("what is said and where it leads", () => {
  it("announces a quarter of the batch at a time", () => {
    expect([0, 1, 2, 3, 4, 5, 6].map((kept) => announcedKept(kept, 6))).toEqual([0, 0, 2, 2, 4, 4, 6])
    expect([1, 2, 3].map((kept) => announcedKept(kept, 3))).toEqual([1, 2, 3])
    expect(announcedKept(19, 20)).toBe(15)
  })

  it("opens the Path on the most recent moment kept, or plainly with none", () => {
    const list = datedBy(items(3), { p0: "2026-12-19T10:00:00Z", p1: "2026-12-20T10:00:00Z" })
    const kept = list.map((item): BatchItem => (item.fromPhoto ? { ...item, status: "kept", momentId: `m-${item.file.name}` } : { ...item, status: "failed" }))
    expect(batchDoneHref(kept)).toBe("/path?focus=m-p1")
    expect(batchDoneHref(list)).toBe("/path")
  })
})
