import { describe, expect, it } from "vitest"
import {
  createLoadGate,
  initialPlayerState,
  playerReducer,
  voiceIsAllItHolds,
  voiceTime,
  type PlayerAction,
  type PlayerState,
} from "./player"

const run = (...actions: PlayerAction[]): PlayerState => actions.reduce(playerReducer, initialPlayerState)
const at = (positionMs: number): PlayerAction => ({ type: "position", positionMs, durationMs: 42000 })

describe("voiceTime", () => {
  it("reads minutes and whole seconds, never rounding up", () => {
    expect(voiceTime(42000)).toBe("0:42")
    expect(voiceTime(60000)).toBe("1:00")
    expect(voiceTime(999)).toBe("0:00")
  })

  it("reads anything that is not a time as zero", () => {
    expect(voiceTime(Infinity)).toBe("0:00")
    expect(voiceTime(NaN)).toBe("0:00")
    expect(voiceTime(-5)).toBe("0:00")
  })
})

describe("playerReducer", () => {
  it("signs first, then plays", () => {
    expect(run({ type: "load" })).toEqual({ phase: "loading", positionMs: 0 })
    expect(run({ type: "load" }, { type: "playing" })).toEqual({ phase: "playing", positionMs: 0 })
  })

  it("pauses and resumes where it was", () => {
    const paused = run({ type: "load" }, { type: "playing" }, at(12000), { type: "paused" })
    expect(paused).toEqual({ phase: "paused", positionMs: 12000 })
    expect(playerReducer(paused, { type: "playing" })).toEqual({ phase: "playing", positionMs: 12000 })
  })

  it("waits for a second tap when the browser refuses to start by itself", () => {
    expect(run({ type: "load" }, { type: "blocked" }).phase).toBe("paused")
  })

  it("is not paused by an old source's event while loading", () => {
    expect(run({ type: "load" }, { type: "paused" }).phase).toBe("loading")
  })

  it("returns to the start when it ends", () => {
    expect(run({ type: "load" }, { type: "playing" }, at(42000), { type: "ended" })).toEqual(initialPlayerState)
  })

  it("fails on an expired link while playing, and Retry loads again", () => {
    const failed = run({ type: "load" }, { type: "playing" }, at(9000), { type: "error" })
    expect(failed).toEqual({ phase: "failed", positionMs: 0 })
    expect(playerReducer(failed, { type: "playing" })).toEqual(failed)
    expect(playerReducer(failed, { type: "load" })).toEqual({ phase: "loading", positionMs: 0 })
  })

  it("ignores a second load and late events after a stop", () => {
    const loading = run({ type: "load" })
    expect(playerReducer(loading, { type: "load" })).toBe(loading)
    const stopped = playerReducer(loading, { type: "stop" })
    for (const type of ["blocked", "paused", "error", "ended"] as const) {
      expect(playerReducer(stopped, { type })).toEqual(initialPlayerState)
    }
  })

  it("keeps the position within the stored duration, whatever the element reports", () => {
    const playing = run({ type: "load" }, { type: "playing" })
    expect(playerReducer(playing, at(1e9)).positionMs).toBe(42000)
    expect(playerReducer(playing, at(Infinity)).positionMs).toBe(0)
    expect(playerReducer(playing, at(-1)).positionMs).toBe(0)
  })
})

describe("createLoadGate", () => {
  it("lets one load run at a time", () => {
    const gate = createLoadGate()
    const first = gate.begin()
    expect(first).not.toBeNull()
    expect(gate.begin()).toBeNull()
    expect(gate.finish(first!)).toBe(true)
    expect(gate.begin()).not.toBeNull()
  })

  it("refuses a load that resolves after leaving or after another action", () => {
    const gate = createLoadGate()
    const stale = gate.begin()!
    gate.cancel()
    expect(gate.finish(stale)).toBe(false)
    const next = gate.begin()!
    expect(gate.finish(stale)).toBe(false)
    expect(gate.finish(next)).toBe(true)
  })
})

describe("voiceIsAllItHolds", () => {
  it("is true with neither a name nor a photo", () => {
    expect(voiceIsAllItHolds({ name: null, snaps: [] })).toBe(true)
    expect(voiceIsAllItHolds({ name: "  ", snaps: [] })).toBe(true)
    expect(voiceIsAllItHolds({ name: "Coffee", snaps: [] })).toBe(false)
    expect(voiceIsAllItHolds({ name: null, snaps: [{ id: "a", storage_path: "u/a", sort_order: 0 }] })).toBe(false)
  })
})
