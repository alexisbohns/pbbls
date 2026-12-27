import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { PictureJob } from "./picture-key"
import type { PictureStore } from "./picture-store"
import { StonePictures } from "./stone-pictures"
import { StudioLost, type OpenStudio, type StoneImage } from "./studio-types"

const job = (pebbleId: string): PictureJob => ({
  inputs: { positiveness: 1, intensity: 2, families: ["joy"], strokes: null, pebbleId, displayed: 44 },
  density: 2,
  night: false,
})
const asker = (away: number, changed = () => {}) => ({ away: () => away, changed })
const file = () => new Blob(["stone"])

/** A device storage in memory. */
function memoryStore() {
  const files = new Map<string, Blob>()
  const store: PictureStore = {
    read: async (key) => files.get(key) ?? null,
    write: async (key, picture) => void files.set(key, picture),
  }
  return { files, store }
}

/** A studio that draws when told, so a test can look in between. */
function studioByHand() {
  const asked: string[] = []
  const answers: Array<{ resolve: (image: StoneImage) => void; reject: (error: Error) => void }> = []
  const close = vi.fn()
  const open = vi.fn<OpenStudio>(async () => ({
    paint: ({ inputs }) => {
      asked.push(inputs.pebbleId)
      return new Promise((resolve, reject) => answers.push({ resolve, reject }))
    },
    close,
  }))
  return { asked, answers, close, open }
}

const settle = () => vi.advanceTimersByTimeAsync(0)

describe("StonePictures", () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.spyOn(console, "error").mockImplementation(() => {})
    vi.spyOn(console, "warn").mockImplementation(() => {})
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it("draws one at a time, the nearest to the middle first, by where they are now", async () => {
    const { store } = memoryStore()
    const { asked, answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store })
    let far = 900
    pictures.ask(job("far"), { away: () => far, changed: () => {} })
    pictures.ask(job("near"), asker(10))
    pictures.ask(job("middle"), asker(300))
    await settle()
    expect(asked).toEqual(["near"])
    // The person scrolls while it draws.
    far = 0
    answers[0].resolve(file())
    await settle()
    expect(asked).toEqual(["near", "far"])
    answers[1].resolve(file())
    await settle()
    expect(asked).toEqual(["near", "far", "middle"])
  })

  it("keeps what it draws, and does not draw it again", async () => {
    const { store, files } = memoryStore()
    const first = studioByHand()
    const changed = vi.fn()
    const pictures = new StonePictures({ openStudio: first.open, store })
    pictures.ask(job("a"), asker(0, changed))
    expect(pictures.look(job("a")).state).toBe("waiting")
    await settle()
    first.answers[0].resolve(file())
    await settle()
    expect(changed).toHaveBeenCalled()
    expect(pictures.look(job("a")).state).toBe("ready")
    expect(files.size).toBe(1)

    const second = studioByHand()
    const later = new StonePictures({ openStudio: second.open, store })
    later.ask(job("a"), asker(0))
    await settle()
    expect(later.look(job("a")).state).toBe("ready")
    expect(second.open).not.toHaveBeenCalled()
  })

  it("draws a stone shown in two places once", async () => {
    const { asked, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    pictures.ask(job("a"), asker(5))
    await settle()
    expect(asked).toEqual(["a"])
  })

  it("leaves out what nobody waits for any more", async () => {
    const { asked, answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    const stop = pictures.ask(job("b"), asker(1))
    await settle()
    stop()
    answers[0].resolve(file())
    await settle()
    expect(asked).toEqual(["a"])
  })

  it("closes the studio once there is nothing to draw", async () => {
    const { answers, open, close } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store, idle: 1000 })
    pictures.ask(job("a"), asker(0))
    await settle()
    answers[0].resolve(file())
    await vi.advanceTimersByTimeAsync(999)
    expect(close).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(1)
    expect(close).toHaveBeenCalledTimes(1)
    pictures.ask(job("b"), asker(0))
    await settle()
    expect(open).toHaveBeenCalledTimes(2)
  })

  it("draws nothing while the page is hidden", async () => {
    const { asked, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.setPaused(true)
    pictures.ask(job("a"), asker(0))
    await settle()
    expect(open).not.toHaveBeenCalled()
    pictures.setPaused(false)
    await settle()
    expect(asked).toEqual(["a"])
  })

  it("starts no stone while the page scrolls, and goes on once it rests", async () => {
    const { asked, answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    pictures.ask(job("b"), asker(1))
    await settle()
    pictures.scrolled()
    answers[0].resolve(file())
    await vi.advanceTimersByTimeAsync(150)
    // What was under way is shown, and the scroll goes on.
    expect(pictures.look(job("a")).state).toBe("ready")
    pictures.scrolled()
    await vi.advanceTimersByTimeAsync(150)
    expect(asked).toEqual(["a"])
    await vi.advanceTimersByTimeAsync(50)
    expect(asked).toEqual(["a", "b"])
  })

  it("starts no stone when the page scrolls while the studio opens", async () => {
    const studio = studioByHand()
    let opened = () => {}
    const open: OpenStudio = async () => {
      await new Promise<void>((resolve) => (opened = resolve))
      return studio.open()
    }
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    await settle()
    pictures.scrolled()
    opened()
    await settle()
    expect(studio.asked).toEqual([])
    await vi.advanceTimersByTimeAsync(200)
    expect(studio.asked).toEqual(["a"])
  })

  it("opens another studio when one is lost, and gives up after three in a row", async () => {
    const { answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    for (let i = 0; i < 3; i++) {
      await settle()
      expect(pictures.look(job("a")).state).toBe("waiting")
      answers[i].reject(new StudioLost())
    }
    await settle()
    expect(open).toHaveBeenCalledTimes(3)
    expect(pictures.look(job("a")).state).toBe("failed")
    pictures.ask(job("b"), asker(0))
    expect(pictures.look(job("b")).state).toBe("failed")
  })

  it("still shows kept pictures on a device that cannot draw", async () => {
    const { store } = memoryStore()
    const { answers, open } = studioByHand()
    const before = new StonePictures({ openStudio: open, store })
    before.ask(job("kept"), asker(0))
    await settle()
    answers[0].resolve(file())
    await settle()
    const pictures = new StonePictures({ openStudio: async () => null, store })
    pictures.ask(job("new"), asker(0))
    await settle()
    expect(pictures.look(job("new")).state).toBe("failed")
    pictures.ask(job("kept"), asker(0))
    await settle()
    expect(pictures.look(job("kept")).state).toBe("ready")
  })

  it("goes on with the others when one stone fails", async () => {
    const { asked, answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    pictures.ask(job("b"), asker(1))
    await settle()
    answers[0].reject(new Error("shader"))
    await settle()
    expect(pictures.look(job("a")).state).toBe("failed")
    expect(asked).toEqual(["a", "b"])
    expect(open).toHaveBeenCalledTimes(1)
  })

  it("tries again later when a studio does not open, offline for one", async () => {
    const studio = studioByHand()
    const open = vi.fn<OpenStudio>().mockRejectedValueOnce(new StudioLost("offline")).mockImplementation(studio.open)
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store })
    pictures.ask(job("a"), asker(0))
    await settle()
    expect(pictures.look(job("a")).state).toBe("waiting")
    expect(open).toHaveBeenCalledTimes(1)
    await vi.advanceTimersByTimeAsync(3000)
    expect(studio.asked).toEqual(["a"])
  })

  it("draws all the same when the device keeps nothing", async () => {
    const refuse = async () => {
      throw new Error("forbidden")
    }
    const { answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store: { read: refuse, write: refuse } })
    pictures.ask(job("a"), asker(0))
    await settle()
    answers[0].resolve(file())
    await settle()
    expect(pictures.look(job("a")).state).toBe("ready")
  })

  it("keeps nothing of a stone that was being drawn when the person signed out", async () => {
    const { store, files } = memoryStore()
    const { answers, open, close } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store })
    pictures.ask(job("a"), asker(0))
    await settle()
    pictures.forget()
    expect(close).toHaveBeenCalled()
    answers[0].resolve(file())
    await settle()
    expect(files.size).toBe(0)
    expect(pictures.look(job("a")).state).toBe("waiting")
  })

  it("draws again what is still on screen after a sign-out, and keeps none of it", async () => {
    const { store, files } = memoryStore()
    const { answers, open } = studioByHand()
    const changed = vi.fn()
    const pictures = new StonePictures({ openStudio: open, store })
    pictures.ask(job("a"), asker(0, changed))
    await settle()
    answers[0].resolve(file())
    await settle()
    files.clear()
    changed.mockClear()
    pictures.forget()
    expect(changed).toHaveBeenCalled()
    expect(pictures.look(job("a")).state).toBe("waiting")
    await settle()
    answers[1].resolve(file())
    await settle()
    expect(pictures.look(job("a")).state).toBe("ready")
    expect(files.size).toBe(0)
  })

  it("does not wait for a storage that never answers", async () => {
    const { asked, open } = studioByHand()
    const { store } = memoryStore()
    const pictures = new StonePictures({ openStudio: open, store: { ...store, read: () => new Promise(() => {}) } })
    pictures.ask(job("a"), asker(0))
    await vi.advanceTimersByTimeAsync(4000)
    expect(asked).toEqual(["a"])
  })

  it("waits once for a silent storage, not once for each stone", async () => {
    const { asked, answers, open } = studioByHand()
    const { store } = memoryStore()
    const pictures = new StonePictures({ openStudio: open, store: { ...store, read: () => new Promise(() => {}) } })
    pictures.ask(job("a"), asker(0))
    await vi.advanceTimersByTimeAsync(3000)
    pictures.ask(job("b"), asker(1))
    await vi.advanceTimersByTimeAsync(1000)
    answers[0].resolve(file())
    await settle()
    expect(asked).toEqual(["a", "b"])
    answers[1].resolve(file())
    pictures.ask(job("c"), asker(2))
    await settle()
    expect(asked).toEqual(["a", "b", "c"])
  })

  it("takes a late answer, and trusts the storage again", async () => {
    const create = vi.spyOn(URL, "createObjectURL")
    const { asked, answers, open } = studioByHand()
    const { store } = memoryStore()
    const reads: Array<(picture: Blob | null) => void> = []
    const pictures = new StonePictures({ openStudio: open, store: { ...store, read: () => new Promise((resolve) => reads.push(resolve)) } })
    pictures.ask(job("a"), asker(0))
    pictures.ask(job("b"), asker(1))
    await vi.advanceTimersByTimeAsync(4000)
    expect(asked).toEqual(["a"])
    // The other tab closes while the first stone is drawn.
    reads[0](file())
    reads[1](file())
    await settle()
    expect(pictures.look(job("a")).state).toBe("ready")
    expect(pictures.look(job("b")).state).toBe("ready")
    answers[0].resolve(file())
    await settle()
    // The drawing that came second is dropped, not left behind.
    expect(create).toHaveBeenCalledTimes(2)
    pictures.ask(job("c"), asker(2))
    await vi.advanceTimersByTimeAsync(3999)
    expect(asked).toEqual(["a"])
    await vi.advanceTimersByTimeAsync(1)
    expect(asked).toEqual(["a", "c"])
  })

  it("makes no picture for a stone let go while it was drawn", async () => {
    const create = vi.spyOn(URL, "createObjectURL")
    const { store, files } = memoryStore()
    const { answers, open } = studioByHand()
    const pictures = new StonePictures({ openStudio: open, store, spare: 0 })
    const stop = pictures.ask(job("a"), asker(0))
    await settle()
    stop()
    answers[0].resolve(file())
    await settle()
    expect(create).not.toHaveBeenCalled()
    expect(files.size).toBe(1)
  })

  it("lets go of the pictures nobody shows, beyond a few", async () => {
    const revoke = vi.spyOn(URL, "revokeObjectURL")
    const open: OpenStudio = async () => ({ paint: async () => file(), close: () => {} })
    const pictures = new StonePictures({ openStudio: open, store: memoryStore().store, spare: 1 })
    const stops = ["a", "b", "c"].map((id) => pictures.ask(job(id), asker(0)))
    await settle()
    expect(revoke).not.toHaveBeenCalled()
    for (const stop of stops) stop()
    expect(revoke).toHaveBeenCalledTimes(2)
    expect(pictures.look(job("c")).state).toBe("ready")
    expect(pictures.look(job("a")).state).toBe("waiting")
  })
})
