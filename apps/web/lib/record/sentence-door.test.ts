import { describe, expect, it } from "vitest"
import { sentenceDoor } from "./sentence-door"

describe("sentenceDoor", () => {
  it("is taken once, so nothing is left over after the sentence is left", () => {
    sentenceDoor.open("m1")
    expect(sentenceDoor.take("m1")).toBe(true)
    expect(sentenceDoor.take("m1")).toBe(false)
  })

  it("is never another moment's, and does not wait for one", () => {
    sentenceDoor.open("m1")
    expect(sentenceDoor.take("m2")).toBe(false)
    expect(sentenceDoor.take("m1")).toBe(false)
  })

  it("was never opened after a reload or for a typed address", () => {
    expect(sentenceDoor.take("m1")).toBe(false)
  })
})
