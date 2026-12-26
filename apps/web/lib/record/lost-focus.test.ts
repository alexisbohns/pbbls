import { describe, expect, it, vi } from "vitest"
import { focusIfLost } from "./lost-focus"

describe("focusIfLost", () => {
  const body = {}

  it("takes over a lost focus without scrolling", () => {
    for (const activeElement of [body, null]) {
      const focus = vi.fn()
      focusIfLost({ activeElement, body }, { focus })
      expect(focus).toHaveBeenCalledWith({ preventScroll: true })
    }
  })

  it("never takes it from what holds it, a field included", () => {
    const focus = vi.fn()
    focusIfLost({ activeElement: {}, body }, { focus })
    expect(focus).not.toHaveBeenCalled()
  })

  it("does nothing with nowhere to go", () => {
    expect(() => focusIfLost({ activeElement: body, body }, null)).not.toThrow()
  })
})
