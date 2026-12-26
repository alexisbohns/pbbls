import { describe, expect, it } from "vitest"
import type { SharingChoice } from "@/lib/data/moment-sharing"
import { isReadyToKeep } from "./ready"

const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"

function choice(over: Partial<SharingChoice>): SharingChoice {
  return {
    hasPhoto: false,
    hasText: true,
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
