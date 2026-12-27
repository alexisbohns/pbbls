import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { leanToward, type Lean } from "./lean"
import { StoneLight } from "./stone-light"

const image = () => ({ close: vi.fn() }) as unknown as ImageBitmap

describe("leanToward", () => {
  const box = { left: 100, top: 100, width: 100, height: 100 }
  it("rests over the middle, leans up and right as positive, and stops at one", () => {
    expect(leanToward(box, 150, 150)).toEqual([0, 0])
    expect(leanToward(box, 310, 310)).toEqual([0.5, -0.5])
    expect(leanToward(box, 5000, -5000)).toEqual([1, 1])
  })
})

describe("StoneLight", () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.stubGlobal("requestAnimationFrame", (tick: (now: number) => void) => setTimeout(() => tick(Date.now()), 16))
    vi.stubGlobal("cancelAnimationFrame", (id: number) => clearTimeout(id))
    vi.spyOn(console, "warn").mockImplementation(() => {})
  })
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  const setUp = () => {
    const studio = { draw: vi.fn(async (lean: Lean) => (void lean, image())), close: vi.fn() }
    const open = vi.fn(async () => studio)
    const show = vi.fn()
    return { studio, open, show, light: new StoneLight({ open, show }) }
  }

  it("asks for nothing until the light leans", () => {
    const { open, light } = setUp()
    light.lean([0, 0])
    expect(open).not.toHaveBeenCalled()
  })

  it("eases to where it leans, then draws no more and closes", async () => {
    const { studio, show, light } = setUp()
    light.lean([1, -1])
    await vi.advanceTimersByTimeAsync(2000)
    const leans = studio.draw.mock.calls.map(([lean]) => lean)
    expect(leans[0][0]).toBeCloseTo(0.2)
    expect(leans.at(-1)![0]).toBeGreaterThan(0.99)
    expect(leans.at(-1)![1]).toBeLessThan(-0.99)
    expect(show).toHaveBeenCalledTimes(leans.length)
    expect(studio.close).not.toHaveBeenCalled()

    await vi.advanceTimersByTimeAsync(20_000)
    expect(studio.draw).toHaveBeenCalledTimes(leans.length)
    expect(studio.close).toHaveBeenCalledTimes(1)
    expect(vi.getTimerCount()).toBe(0)
  })

  it("waits for an image before it asks for the next", async () => {
    const { studio, light } = setUp()
    let give: (drawn: ImageBitmap) => void = () => {}
    studio.draw.mockImplementation(() => new Promise((resolve) => (give = resolve)))
    light.lean([1, 0])
    await vi.advanceTimersByTimeAsync(200)
    light.lean([0, 1])
    await vi.advanceTimersByTimeAsync(200)
    expect(studio.draw).toHaveBeenCalledTimes(1)
    give(image())
    await vi.advanceTimersByTimeAsync(20)
    expect(studio.draw).toHaveBeenCalledTimes(2)
  })

  it("drops what was under way when it is closed", async () => {
    const { studio, show, light } = setUp()
    const late = image()
    let give: (drawn: ImageBitmap) => void = () => {}
    studio.draw.mockImplementation(() => new Promise((resolve) => (give = resolve)))
    light.lean([1, 0])
    await vi.advanceTimersByTimeAsync(50)
    light.close()
    give(late)
    await vi.advanceTimersByTimeAsync(50)
    expect(show).not.toHaveBeenCalled()
    expect(late.close).toHaveBeenCalled()
  })

  it("closes a studio that opened too late", async () => {
    const { studio, light } = setUp()
    light.lean([1, 0])
    light.close()
    await vi.advanceTimersByTimeAsync(50)
    expect(studio.close).toHaveBeenCalled()
    expect(studio.draw).not.toHaveBeenCalled()
  })

  it("starts again after a failure, at the next lean", async () => {
    const { studio, open, light } = setUp()
    studio.draw.mockRejectedValueOnce(new Error("lost"))
    light.lean([1, 0])
    await vi.advanceTimersByTimeAsync(100)
    expect(studio.close).toHaveBeenCalledTimes(1)
    light.lean([0, 1])
    await vi.advanceTimersByTimeAsync(100)
    expect(open).toHaveBeenCalledTimes(2)
  })
})
