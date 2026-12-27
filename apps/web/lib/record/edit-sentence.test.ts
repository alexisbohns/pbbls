import { describe, expect, it } from "vitest"
import { editExit, editSteps } from "./edit-sentence"
import { previousIn, stepIndexIn } from "./steps"

describe("editExit", () => {
  const still = { pushed: 2, saving: false, leaving: false, moving: false }

  it("closes down to the page's own entry, whatever was walked", () => {
    expect(editExit("close", still)).toBe(2)
    expect(editExit("close", { ...still, pushed: 1 })).toBe(1)
  })

  it("closes nothing while saving, leaving, or already on the way", () => {
    for (const held of ["saving", "leaving", "moving"]) expect(editExit("close", { ...still, [held]: true }), held).toBe(0)
  })

  it("has nothing to close on the page's own entry", () => {
    expect(editExit("close", { ...still, pushed: 0 })).toBe(0)
  })

  it("leaves from the page's own entry, even as the save ends", () => {
    expect(editExit("leave", { ...still, saving: true, leaving: true })).toBe(2)
    expect(editExit("leave", { ...still, pushed: 0, leaving: true })).toBe(0)
  })
})

describe("editSteps", () => {
  it("puts the page right under the question pressed, so that Back from it closes the sentence", () => {
    expect(editSteps("emotion")).toEqual(["page", "emotion", "domain"])
    expect(previousIn(editSteps("emotion"), "emotion")).toBe("page")
    expect(previousIn(editSteps("domain"), "domain")).toBe("page")
  })

  it("walks back question by question down to the one it opened at", () => {
    const steps = editSteps("duration")
    expect(steps).toEqual(["page", "duration", "polarity", "emotion", "domain"])
    expect(previousIn(steps, "domain")).toBe("emotion")
    expect(stepIndexIn(steps, "page")).toBe(0)
  })

  it("gives the same list every time: the history hook keeps an index into it", () => {
    expect(editSteps("polarity")).toBe(editSteps("polarity"))
  })
})
