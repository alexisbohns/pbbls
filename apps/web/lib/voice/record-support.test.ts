import { describe, expect, it } from "vitest"
import { canRecordVoice, hasRecorder, isMicrophoneRefused, VOICE_MIME } from "./record-support"

describe("canRecordVoice", () => {
  it("needs the exact format the phones read", () => {
    expect(canRecordVoice(undefined)).toBe(false)
    expect(canRecordVoice((type) => type === "audio/mp4")).toBe(false)
    expect(canRecordVoice((type) => type === VOICE_MIME)).toBe(true)
  })
})

describe("hasRecorder", () => {
  const navigator = { mediaDevices: { getUserMedia: () => {} } }
  const MediaRecorder = { isTypeSupported: (type: string) => type === VOICE_MIME }

  it("needs both the recorder and a microphone to ask for", () => {
    expect(hasRecorder({ navigator, MediaRecorder })).toBe(true)
    expect(hasRecorder({ navigator })).toBe(false)
    expect(hasRecorder({ navigator, MediaRecorder: {} })).toBe(false)
    // A page that is not secure has no `mediaDevices`.
    expect(hasRecorder({ navigator: {}, MediaRecorder })).toBe(false)
    expect(hasRecorder({})).toBe(false)
  })
})

describe("isMicrophoneRefused", () => {
  const named = (name: string) => Object.assign(new Error("no"), { name })

  it("tells a refusal from a microphone that is missing or taken", () => {
    expect(isMicrophoneRefused(named("NotAllowedError"))).toBe(true)
    expect(isMicrophoneRefused(named("NotFoundError"))).toBe(false)
    expect(isMicrophoneRefused(named("NotReadableError"))).toBe(false)
    expect(isMicrophoneRefused("no")).toBe(false)
  })
})
