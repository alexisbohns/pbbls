import { describe, expect, it } from "vitest"
import type { SharingChoice } from "@/lib/data/moment-sharing"
import { nothingWords, voiceSeenBy } from "./nothing-words"
import { isReadyToKeep } from "./ready"
import type { SaveWords } from "./save-words"

const choice = (over: Partial<SharingChoice> = {}): SharingChoice => ({
  hasPhoto: false,
  hasText: false,
  hasVoice: true,
  level: "people",
  connectionIds: ["c1"],
  photo: { current: null, usual: { status: "known", answer: null }, picked: null },
  ...over,
})
const LEA: SaveWords = { key: "one", values: { name: "Léa" } }
const refused = { current: null, usual: { status: "known", answer: null }, picked: false } as const

describe("nothingWords", () => {
  it("says who will not hear a voice that has no name and no words, and holds the button", () => {
    expect(nothingWords(choice(), LEA)).toEqual({ key: "unheardOne", values: { name: "Léa" } })
    expect(nothingWords(choice({ connectionIds: ["c1", "c2"] }), { key: "many", values: { count: 2 } })).toEqual({ key: "unheard" })
    expect(nothingWords(choice({ level: "connections" }), { key: "connections" })).toEqual({ key: "unheard" })
    expect(nothingWords(choice({ level: "public" }), { key: "public" })).toEqual({ key: "unheard" })
    expect(isReadyToKeep(choice())).toBe(false)
  })

  it("says the same of a voice whose photo is not shared, and nothing while the photo is undecided", () => {
    expect(nothingWords(choice({ hasPhoto: true, photo: refused }), LEA)).toMatchObject({ key: "unheardOne" })
    expect(nothingWords(choice({ hasPhoto: true }), LEA)).toBeNull()
  })

  it("is silent once there is a name or words, or while only its owner sees it", () => {
    expect(nothingWords(choice({ hasText: true }), LEA)).toBeNull()
    expect(isReadyToKeep(choice({ hasText: true }))).toBe(true)
    expect(nothingWords(choice({ level: "secret" }), { key: "me" })).toBeNull()
  })

  it("keeps the words of a moment without a voice", () => {
    expect(nothingWords(choice({ hasVoice: false }), LEA)).toEqual({ key: "showsNothing" })
    expect(nothingWords(choice({ hasVoice: false, hasPhoto: true, photo: refused }), LEA)).toEqual({ key: "showsNothingPhoto" })
  })
})

describe("voiceSeenBy", () => {
  it("names the one person who sees a voice's name and date", () => {
    expect(voiceSeenBy(choice({ hasText: true }), LEA, true)).toBe("Léa")
  })

  it("is silent when more than that is shown, or to more than one", () => {
    expect(voiceSeenBy(choice({ hasText: true }), LEA, false)).toBeNull()
    expect(voiceSeenBy(choice({ hasText: true, hasPhoto: true }), LEA, true)).toBeNull()
    expect(voiceSeenBy(choice({ hasText: true, hasVoice: false }), LEA, true)).toBeNull()
    expect(voiceSeenBy(choice({ hasText: true, level: "public" }), { key: "public" }, true)).toBeNull()
  })
})
