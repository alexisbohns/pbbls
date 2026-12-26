import { describe, expect, it } from "vitest"
import { isKeyboardOpen } from "./keyboard-open"

describe("isKeyboardOpen", () => {
  it("is open when a text field is focused and the screen lost a keyboard's height", () => {
    expect(isKeyboardOpen(812, 460, true)).toBe(true)
  })

  it("is closed with no text field focused", () => {
    expect(isKeyboardOpen(812, 460, false)).toBe(false)
  })

  it("is closed for a browser bar, or a hardware keyboard", () => {
    expect(isKeyboardOpen(812, 760, true)).toBe(false)
    expect(isKeyboardOpen(812, 812, true)).toBe(false)
  })
})
