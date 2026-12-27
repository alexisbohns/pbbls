import { describe, expect, it } from "vitest"
import { momentSharing } from "@/lib/data/moment-sharing"
import { buttonWords, saveWords } from "./save-words"

describe("saveWords", () => {
  it.each(["connections", "public"] as const)("names the level %s", (level) => {
    expect(saveWords(momentSharing(level), [])).toEqual({ key: level })
  })

  it("says Me for a moment nobody else sees", () => {
    expect(saveWords(momentSharing("secret"), [])).toEqual({ key: "me" })
    expect(saveWords(momentSharing("people", []), [])).toEqual({ key: "me" })
  })

  it("names one or two people, and counts from three", () => {
    expect(saveWords(momentSharing("people", ["a"]), ["Léa"])).toEqual({ key: "one", values: { name: "Léa" } })
    expect(saveWords(momentSharing("people", ["a", "b"]), ["Léa", "Tom"])).toEqual({
      key: "two",
      values: { first: "Léa", second: "Tom" },
    })
    expect(saveWords(momentSharing("people", ["a", "b", "c"]), ["Léa", "Tom", "Inès"])).toEqual({
      key: "many",
      values: { count: 3 },
    })
  })

  it("counts people whose names are not all known", () => {
    expect(saveWords(momentSharing("people", ["a"]), [])).toEqual({ key: "many", values: { count: 1 } })
    expect(saveWords(momentSharing("people", ["a", "b"]), ["Léa"])).toEqual({ key: "many", values: { count: 2 } })
  })
})

describe("buttonWords", () => {
  it("says what Keep or Show would do", () => {
    expect(buttonWords("keep", "me", false)).toEqual({ verb: "keep", idle: false })
    expect(buttonWords("show", "one", true)).toEqual({ verb: "show", idle: false })
  })

  it("has nothing to do on a kept moment left at Me", () => {
    expect(buttonWords("show", "me", false)).toEqual({ verb: "show", idle: true })
  })

  it("says Keep for me when a shared moment goes back to Me", () => {
    expect(buttonWords("show", "me", true)).toEqual({ verb: "keep", idle: false })
  })
})
