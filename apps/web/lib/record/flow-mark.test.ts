import { describe, expect, it } from "vitest"
import { editSteps } from "./edit-sentence"
import { markEntry, ownIndex, ownStep } from "./flow-mark"
import { SENTENCE_STEPS } from "./sentence"

const router = { __NA: true, tree: ["record"] }

describe("a flow's marks in the history", () => {
  it("keep the router's own state, and read back as the step written", () => {
    const entry = markEntry(router, "sentence:m1", SENTENCE_STEPS, 2)
    expect(entry).toMatchObject(router)
    expect(ownIndex(entry, "sentence:m1")).toBe(2)
    expect(ownStep(entry, "sentence:m1", SENTENCE_STEPS)).toBe(2)
  })

  it("are nothing to another flow, nor to the same one on another moment", () => {
    const entry = markEntry(router, "sentence:m1", SENTENCE_STEPS, 2)
    for (const flow of ["edit:m1", "sentence:m2"]) {
      expect(ownIndex(entry, flow)).toBeNull()
      // Emotion is the third of both lists: only the flow tells them apart.
      expect(ownStep(entry, flow, editSteps("polarity"))).toBeNull()
    }
  })

  it("never show another question when the sentence was opened at a different one", () => {
    const entry = markEntry(router, "edit:m1", editSteps("emotion"), 1)
    expect(ownStep(entry, "edit:m1", editSteps("emotion"))).toBe(1)
    expect(ownStep(entry, "edit:m1", editSteps("duration"))).toBeNull()
    // Still the flow's own, and one above its page.
    expect(ownIndex(entry, "edit:m1")).toBe(1)
  })

  it.each([[null], [undefined], ["x"], [router], [{ pbblsRecordStep: 2 }], [{ pbblsRecordStep: 2, pbblsRecordDepth: 1 }]])(
    "are not found in %j",
    (state) => {
      expect(ownIndex(state, "edit:m1")).toBeNull()
      expect(ownStep(state, "edit:m1", editSteps("duration"))).toBeNull()
    },
  )
})
