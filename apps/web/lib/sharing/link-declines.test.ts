import { describe, expect, it } from "vitest"
import type { DraftStorage } from "@/lib/record/complete-draft-store"
import { clearAllLinkDeclines, decline, isDeclined, LINK_DECLINES_PREFIX } from "./link-declines"

function fakeStorage(seed: Record<string, string> = {}): DraftStorage & { map: Map<string, string> } {
  const map = new Map(Object.entries(seed))
  return {
    map,
    getItem: (key) => map.get(key) ?? null,
    setItem: (key, value) => void map.set(key, value),
    removeItem: (key) => void map.delete(key),
    key: (i) => [...map.keys()][i] ?? null,
    get length() {
      return map.size
    },
  }
}

const OWNER = "0B0C3A52-6D2E-4A8E-9A55-2F2B7F0C9D11"
const SOUL = "57D15E67-afef-43f7-b467-e823aa2e8084"
const PEER = "A1A2085E-59bb-4920-9a97-6f5a08333ea0"

describe("declined links", () => {
  it("remembers one pair, for one owner, whatever the case of the ids", () => {
    const store = fakeStorage()
    decline(store, OWNER, SOUL, PEER)
    expect(isDeclined(store, OWNER.toLowerCase(), SOUL.toLowerCase(), PEER.toLowerCase())).toBe(true)
    expect(isDeclined(store, OWNER, SOUL, "other")).toBe(false)
    expect(isDeclined(store, OWNER, "other", PEER)).toBe(false)
    expect(isDeclined(store, "other", SOUL, PEER)).toBe(false)
  })

  it("adds to what is there, once", () => {
    const store = fakeStorage()
    decline(store, OWNER, SOUL, PEER)
    decline(store, OWNER, "s2", "c2")
    decline(store, OWNER, SOUL, PEER)
    expect(isDeclined(store, OWNER, SOUL, PEER)).toBe(true)
    expect(isDeclined(store, OWNER, "s2", "c2")).toBe(true)
    const [[key, value]] = [...store.map]
    expect(key).toBe(LINK_DECLINES_PREFIX + OWNER.toLowerCase())
    expect(value).toBe(value.toLowerCase())
    expect(JSON.parse(value)).toHaveLength(2)
  })

  it.each(["{", "null", "{}", "[1, null]"])("reads %j as nothing declined, and writes over it", (raw) => {
    const store = fakeStorage({ [LINK_DECLINES_PREFIX + OWNER.toLowerCase()]: raw })
    expect(isDeclined(store, OWNER, SOUL, PEER)).toBe(false)
    decline(store, OWNER, SOUL, PEER)
    expect(isDeclined(store, OWNER, SOUL, PEER)).toBe(true)
  })

  it("forgets every account's at sign-out, and nothing else", () => {
    const store = fakeStorage({ theme: "dark" })
    decline(store, OWNER, SOUL, PEER)
    decline(store, "other", SOUL, PEER)
    clearAllLinkDeclines(store)
    expect([...store.map.keys()]).toEqual(["theme"])
  })
})
