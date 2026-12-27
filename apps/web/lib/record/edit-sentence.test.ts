import { describe, expect, it } from "vitest"
import { editSteps } from "./edit-sentence"
import { previousIn, stepIndexIn } from "./steps"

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
