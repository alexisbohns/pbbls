import { describe, expect, it } from "vitest"
import { scrollsWith, swipeOf } from "./swipe"

describe("swipeOf", () => {
  const from = { x: 200, y: 400 }

  it("reads a clear vertical move, whichever way", () => {
    expect(swipeOf(from, { x: 205, y: 340 })).toBe("up")
    expect(swipeOf(from, { x: 190, y: 460 })).toBe("down")
  })

  it("is nothing for a short move or a tap", () => {
    expect(swipeOf(from, { x: 200, y: 380 })).toBeNull()
    expect(swipeOf(from, from)).toBeNull()
  })

  it("is nothing for a move that is mostly sideways", () => {
    expect(swipeOf(from, { x: 290, y: 340 })).toBeNull()
    expect(swipeOf(from, { x: 110, y: 460 })).toBeNull()
  })
})

describe("scrollsWith", () => {
  const box = (scrollTop: number) => ({ scrollTop, scrollHeight: 500, clientHeight: 300 })

  it("says whether content is left the way the finger pulls", () => {
    expect(scrollsWith(box(0), "up")).toBe(true)
    expect(scrollsWith(box(0), "down")).toBe(false)
    expect(scrollsWith(box(100), "down")).toBe(true)
    expect(scrollsWith(box(200), "up")).toBe(false)
  })

  it("ignores the half pixel a zoomed page leaves", () => {
    expect(scrollsWith({ scrollTop: 0, scrollHeight: 301, clientHeight: 300 }, "up")).toBe(false)
  })
})
