import { describe, expect, it } from "vitest"
import type { SharingChoice } from "@/lib/data/moment-sharing"
import { foldedPress, isReadyToKeep } from "./ready"

const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"

function choice(over: Partial<SharingChoice>): SharingChoice {
  return {
    hasPhoto: false,
    hasText: true,
    hasVoice: false,
    level: "secret",
    connectionIds: [],
    photo: { current: null, usual: { status: "known", answer: null }, picked: null },
    ...over,
  }
}

describe("isReadyToKeep", () => {
  it("is ready for Me, with or without a name", () => {
    expect(isReadyToKeep(choice({}))).toBe(true)
    expect(isReadyToKeep(choice({ hasText: false, hasPhoto: true }))).toBe(true)
  })

  it("waits for the photo answer", () => {
    expect(isReadyToKeep(choice({ level: "connections", hasPhoto: true }))).toBe(false)
  })

  it("refuses to share nothing", () => {
    expect(isReadyToKeep(choice({ level: "people", connectionIds: [LEA], hasText: false }))).toBe(false)
  })

  it("reads people with nobody left as Me", () => {
    expect(isReadyToKeep(choice({ level: "people", hasPhoto: true, hasText: false }))).toBe(true)
  })
})

describe("foldedPress", () => {
  const unanswered = choice({ level: "people", connectionIds: [LEA], hasPhoto: true })

  it("asks for the photo answer rather than saving, while Enter stays not ready", () => {
    expect(foldedPress(unanswered, false)).toBe("photo")
    expect(foldedPress({ ...unanswered, level: "public" }, false)).toBe("photo")
    expect(isReadyToKeep(unanswered)).toBe(false)
  })

  it("saves a complete choice", () => {
    expect(foldedPress(choice({}), false)).toBe("save")
    expect(foldedPress(choice({ level: "people", hasPhoto: true }), false)).toBe("save")
  })

  it("waits when the page holds it back, when nothing would show, and while the usual answer loads", () => {
    expect(foldedPress(unanswered, true)).toBe("wait")
    expect(foldedPress(choice({ level: "connections", hasText: false }), false)).toBe("wait")
    const loading = { current: null, usual: { status: "loading" as const }, picked: null }
    expect(foldedPress({ ...unanswered, photo: loading }, false)).toBe("wait")
  })
})
