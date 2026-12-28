import { describe, expect, it } from "vitest"
import { sharingTurn } from "./sharing-turn"

describe("sharingTurn", () => {
  it("keeps the sheet shut while a share runs, and the other way round", () => {
    const turn = sharingTurn()
    expect(turn.take("share")).toBe(true)
    expect(turn.take("sheet")).toBe(false)
    turn.release("share")
    expect(turn.take("sheet")).toBe(true)
    expect(turn.take("share")).toBe(false)
    expect(turn.holder()).toBe("sheet")
  })

  it("passes from a share to the sheet it asked for, which the share's end does not free", () => {
    const turn = sharingTurn()
    turn.take("share")
    turn.pass("sheet")
    turn.release("share")
    expect(turn.take("share")).toBe(false)
    turn.release("sheet")
    expect(turn.take("share")).toBe(true)
  })
})
