import { afterEach, describe, expect, it, vi } from "vitest"
import { createLevelMeter } from "./level-meter"

afterEach(() => vi.unstubAllGlobals())

describe("createLevelMeter", () => {
  it("leaves no audio context open when it fails halfway", () => {
    const close = vi.fn(async () => {})
    class Context {
      state = "running"
      close = close
      createAnalyser = () => ({ fftSize: 0 })
      createMediaStreamSource = () => {
        throw new Error("no audio track")
      }
    }
    vi.stubGlobal("AudioContext", Context)
    expect(() => createLevelMeter({} as MediaStream)).toThrow("no audio track")
    expect(close).toHaveBeenCalledOnce()
  })
})
