import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { inAppLinkHref } from "./in-app-link"

// Node has no DOM: just enough of an element to be found from a click.
class FakeElement {
  constructor(private readonly href: string | null) {}
  closest() {
    return this.href === null ? null : { getAttribute: () => this.href }
  }
}

const press = (href: string | null, over: Partial<MouseEvent> = {}) =>
  inAppLinkHref({ button: 0, metaKey: false, ctrlKey: false, shiftKey: false, target: new FakeElement(href) as unknown as EventTarget, ...over })

describe("a press on a link of the app", () => {
  beforeEach(() => vi.stubGlobal("Element", FakeElement))
  afterEach(() => vi.unstubAllGlobals())

  it("gives where it leads", () => {
    expect(press("/souls")).toBe("/souls")
  })

  it("leaves other sites, plain presses and new tabs alone", () => {
    expect(press("https://example.com")).toBeNull()
    expect(press("//example.com")).toBeNull()
    expect(press(null)).toBeNull()
    expect(press("/souls", { metaKey: true })).toBeNull()
    expect(press("/souls", { button: 1 })).toBeNull()
    expect(press("/souls", { target: null })).toBeNull()
  })
})
