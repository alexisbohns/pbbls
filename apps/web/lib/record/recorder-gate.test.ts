import { describe, expect, it } from "vitest"
import { recorderGate } from "./recorder-gate"

describe("recorderGate", () => {
  it("keeps the recorder shut while a way out runs, until it comes to nothing", () => {
    const gate = recorderGate(() => false)
    expect(gate.mayRecord()).toBe(true)
    expect(gate.leave()).toBe(true)
    expect(gate.mayRecord()).toBe(false)
    expect(gate.leaving()).toBe(true)
    gate.stay()
    expect(gate.mayRecord()).toBe(true)
  })

  it("lets nobody leave, nor open another sheet, while the recorder is there", () => {
    let open = true
    const gate = recorderGate(() => open)
    expect(gate.leave()).toBe(false)
    expect(gate.leaving()).toBe(false)
    expect(gate.mayMove()).toBe(false)
    expect(gate.mayRecord()).toBe(false)
    open = false
    expect(gate.leave()).toBe(true)
  })
})
