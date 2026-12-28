import { describe, expect, it } from "vitest"
import {
  keptDuration,
  loudness,
  NO_RECORDING,
  recordingReducer,
  secondsLeft,
  untilNextSecond,
  type Recording,
  type RecordingAction,
} from "./recording"

describe("keptDuration", () => {
  it("is what the server accepts, or null when too short", () => {
    expect(keptDuration(999)).toBeNull()
    expect(keptDuration(1000)).toBe(1000)
    expect(keptDuration(42_000.4)).toBe(42_000)
    expect(keptDuration(60_000)).toBe(60_000)
    expect(keptDuration(60_420)).toBe(60_000)
  })
})

describe("the time left", () => {
  it("goes from 1:00 to 0:00", () => {
    expect(secondsLeft(0)).toBe(60)
    expect(secondsLeft(59_000)).toBe(1)
    expect(secondsLeft(59_500)).toBe(0)
    expect(secondsLeft(61_000)).toBe(0)
  })

  it("is read again just when it changes", () => {
    for (const elapsed of [0, 499, 500, 1_499, 1_500, 30_123.4]) {
      const wait = untilNextSecond(elapsed)
      expect(wait).toBeGreaterThan(0)
      expect(wait).toBeLessThanOrEqual(1000)
      expect(secondsLeft(elapsed + wait)).toBe(secondsLeft(elapsed) - 1)
    }
  })
})

describe("recordingReducer", () => {
  const after = (...actions: RecordingAction[]) => actions.reduce(recordingReducer, NO_RECORDING)
  const done: RecordingAction = { type: "done", blob: new Blob(["x"]), durationMs: 2000, startedAt: "2026-12-28T09:00:00.000Z" }

  it("asks, records, then holds what was said", () => {
    expect(after({ type: "ask" })).toEqual({ status: "asking" })
    expect(after({ type: "ask" }, { type: "granted" })).toEqual({ status: "recording", elapsedMs: 0 })
    expect(after({ type: "ask" }, { type: "granted" }, { type: "elapsed", elapsedMs: 1500 })).toEqual({
      status: "recording",
      elapsedMs: 1500,
    })
    expect(after({ type: "ask" }, { type: "granted" }, done)).toMatchObject({ status: "done", durationMs: 2000 })
  })

  it("can be started again after anything but a live recording", () => {
    for (const status of ["denied", "failed", "tooShort", "idle"] as const) {
      expect(recordingReducer({ status }, { type: "ask" })).toEqual({ status: "asking" })
    }
    const recording: Recording = { status: "recording", elapsedMs: 10 }
    expect(recordingReducer(recording, { type: "ask" })).toBe(recording)
  })

  it("ignores what comes too late", () => {
    for (const action of [done, { type: "granted" }, { type: "failed" }, { type: "elapsed", elapsedMs: 1 }] as const) {
      expect(recordingReducer(NO_RECORDING, action)).toBe(NO_RECORDING)
    }
  })
})

describe("loudness", () => {
  it("is 0 in silence and never more than 1", () => {
    expect(loudness(new Float32Array(8))).toBe(0)
    expect(loudness(new Float32Array(0))).toBe(0)
    expect(loudness(new Float32Array(8).fill(1))).toBe(1)
    expect(loudness(new Float32Array(8).fill(0.1))).toBeCloseTo(0.4)
  })
})
