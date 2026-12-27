import { describe, expect, it } from "vitest"
import { hiddenAbove, isKeyboardOpen, keyboardInset } from "./keyboard-open"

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

describe("the keyboard's threshold", () => {
  it("is closed at 120 px lost, open just past it", () => {
    expect(isKeyboardOpen(812, 693, true)).toBe(false)
    expect(isKeyboardOpen(812, 692, true)).toBe(false)
    expect(isKeyboardOpen(812, 691, true)).toBe(true)
  })
})

describe("keyboardInset", () => {
  it("is what the keyboard covers from the bottom", () => {
    expect(keyboardInset(812, { height: 460, offsetTop: 0, scale: 1 }, true)).toBe(352)
  })

  it("takes off how far the visual viewport is scrolled", () => {
    expect(keyboardInset(812, { height: 460, offsetTop: 100, scale: 1 }, true)).toBe(252)
    expect(keyboardInset(812, { height: 460.4, offsetTop: 100.2, scale: 1 }, true)).toBe(251)
  })

  it("adds the navigation bar Chrome on Android leaves out", () => {
    // Measured on a Pixel 8: the keyboard starts at 428 to 430, Chrome says 454.
    expect(keyboardInset(808, { height: 453.71, offsetTop: 0, scale: 1 }, true, 24)).toBe(378)
    expect(keyboardInset(808, { height: 808, offsetTop: 0, scale: 1 }, true, 24)).toBeNull()
  })

  it("never goes below the bottom", () => {
    expect(keyboardInset(812, { height: 460, offsetTop: 400, scale: 1 }, true)).toBe(0)
  })

  it("does not read a pinch zoom as a keyboard", () => {
    expect(keyboardInset(812, { height: 406, offsetTop: 0, scale: 2 }, true)).toBeNull()
  })

  it("is null with no keyboard", () => {
    expect(keyboardInset(812, { height: 460, offsetTop: 0, scale: 1 }, false)).toBeNull()
    expect(keyboardInset(812, { height: 760, offsetTop: 0, scale: 1 }, true)).toBeNull()
  })
})

describe("hiddenAbove", () => {
  const viewport = { height: 390, offsetTop: 300 }

  it("is 0 for a field in sight, at the edge too", () => {
    expect(hiddenAbove({ top: 545, bottom: 595 }, viewport)).toBe(0)
    expect(hiddenAbove({ top: 300, bottom: 350 }, viewport)).toBe(0)
  })

  it("brings a field back under the status bar, cut or out of sight", () => {
    expect(hiddenAbove({ top: 294, bottom: 344 }, viewport)).toBe(78)
    expect(hiddenAbove({ top: 200, bottom: 250 }, viewport)).toBe(172)
  })

  it("leaves a long text whose end is in sight", () => {
    expect(hiddenAbove({ top: -200, bottom: 500 }, viewport)).toBe(0)
  })

  it("keeps less room on a short screen", () => {
    expect(hiddenAbove({ top: -10, bottom: 40 }, { height: 160, offsetTop: 0 })).toBe(50)
  })
})
