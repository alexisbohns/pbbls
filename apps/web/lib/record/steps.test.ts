import { describe, expect, it } from "vitest"
import { heldMove } from "./steps"

/** The entries above the flow's first one, after the move is undone from where it landed. */
function undone(popped: number, held: number): { entries: number[]; at: number } {
  const { push, go } = heldMove(popped, held)
  const entries = push.length > 0 ? [...Array.from({ length: popped + 1 }, (_, i) => i), ...push] : [0, 1, 2, 3]
  return { entries, at: (push.length > 0 ? entries.length - 1 : popped) + go }
}

describe("heldMove", () => {
  it("puts back the entry a Back popped, one per step", () => {
    expect(undone(1, 2)).toEqual({ entries: [0, 1, 2], at: 2 })
  })

  it("puts back every entry a longer Back popped, so the count stays right", () => {
    expect(undone(0, 3)).toEqual({ entries: [0, 1, 2, 3], at: 3 })
  })

  it("walks back from a Forward instead of adding an entry", () => {
    expect(undone(3, 2)).toEqual({ entries: [0, 1, 2, 3], at: 2 })
  })

  it("does nothing on the step itself, where that walk lands", () => {
    expect(heldMove(2, 2)).toEqual({ push: [], go: 0 })
  })
})
