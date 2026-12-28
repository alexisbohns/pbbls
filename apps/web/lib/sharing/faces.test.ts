import { describe, expect, it } from "vitest"
import type { Connection, MomentAudience } from "@/lib/types"
import { afterPersonTap, faceNames, facesFor, stackLabel, foldedFaces, orderSuggestions, serverAnswerAgain, suggestAgain, type Face } from "./faces"

const ALL = ["lea", "tom", "ines", "max", "noa", "sam", "zoe", "eli"]

/** The row as words: `+` is a lit face. */
function row(faces: Face[]): string[] {
  return faces.map((face) => {
    if (face.kind === "other") return "other"
    if (face.kind === "stack") return `stack ${face.ids.join(",")} +${face.more}`
    const name = face.kind === "person" ? face.id : face.kind
    return face.on ? `${name}+` : name
  })
}

function faces(
  level: MomentAudience,
  pickedIds: string[],
  connectionIds: string[] | null = ALL,
  suggestedIds: string[] = ["lea", "tom", "ines"],
): string[] {
  return row(facesFor({ level, pickedIds, connectionIds, suggestedIds }))
}

describe("facesFor", () => {
  it("offers no My connections with no connection", () => {
    expect(faces("secret", [], [], [])).toEqual(["me+", "other", "public"])
  })

  it("still offers My connections while they are unknown", () => {
    expect(faces("secret", [], null, [])).toEqual(["me+", "other", "connections", "public"])
  })

  it("draws two suggested people, none lit", () => {
    expect(faces("secret", [])).toEqual(["me+", "lea", "tom", "other", "connections", "public"])
  })

  it("puts someone picked who is not suggested first", () => {
    expect(faces("people", ["ines"], ALL, ["lea", "tom"])).toEqual([
      "me",
      "ines+",
      "lea",
      "other",
      "connections",
      "public",
    ])
  })

  it("leaves the suggested faces where they are when one is picked", () => {
    expect(faces("people", ["tom"])).toEqual(["me", "lea", "tom+", "other", "connections", "public"])
    expect(faces("people", ["tom", "lea"])).toEqual(["me", "lea+", "tom+", "other", "connections", "public"])
  })

  it("never leaves a picked person off the row", () => {
    expect(faces("people", ["tom", "ines"])).toEqual(["me", "ines+", "tom+", "other", "connections", "public"])
  })

  it("gives two picked people their places over the suggested ones, both lit", () => {
    expect(faces("people", ["ines", "lea"], ALL, ["lea", "tom"])).toEqual([
      "me",
      "ines+",
      "lea+",
      "other",
      "connections",
      "public",
    ])
  })

  it("stacks from three, and counts past four", () => {
    expect(faces("people", ALL.slice(0, 3))).toEqual(["me", "stack lea,tom,ines +0", "connections", "public"])
    expect(faces("people", ALL.slice(0, 4))).toEqual(["me", "stack lea,tom,ines,max +0", "connections", "public"])
    expect(faces("people", ALL.slice(0, 5))).toEqual(["me", "stack lea,tom,ines +2", "connections", "public"])
    expect(faces("people", ALL)).toEqual(["me", "stack lea,tom,ines +5", "connections", "public"])
  })

  it("does not draw a suggested or picked id that is no longer a connection", () => {
    expect(faces("secret", [], ["tom"])).toEqual(["me+", "tom", "other", "connections", "public"])
    expect(faces("people", ["lea"], ["tom"])).toEqual(["me+", "tom", "other", "connections", "public"])
  })

  it("keeps who is picked on the row while the connections are unknown", () => {
    expect(faces("people", ["ines"], null)).toEqual(["me", "ines+", "other", "connections", "public"])
  })

  it("lights no person at My connections or Public, whoever was picked before", () => {
    expect(faces("connections", ALL)).toEqual(["me", "lea", "tom", "other", "connections+", "public"])
    expect(faces("public", ["ines"])).toEqual(["me", "lea", "tom", "other", "connections", "public+"])
  })

  it("lights My connections when that is the level, even with no connection left", () => {
    expect(faces("connections", [], [], [])).toEqual(["me", "other", "connections+", "public"])
  })
})

describe("afterPersonTap", () => {
  it.each([
    ["secret", [], "lea", "people", ["lea"]],
    ["people", ["lea"], "tom", "people", ["lea", "tom"]],
    ["people", ["lea"], "lea", "secret", []],
    ["connections", [], "lea", "people", ["lea"]],
    ["public", [], "lea", "people", ["lea"]],
    // Picked before the level changed: not lit, so not brought back.
    ["connections", ["tom"], "lea", "people", ["lea"]],
    ["secret", ["lea"], "lea", "people", ["lea"]],
  ] as const)("from %s %j, tapping %s gives %s %j", (level, picked, id, nextLevel, nextIds) => {
    expect(afterPersonTap(level, picked, id)).toEqual({ level: nextLevel, connectionIds: nextIds })
  })
})

describe("faceNames", () => {
  const connections: Connection[] = [
    { id: "lea", connectedAt: "2026-10-12T08:30:00+00:00", peer: { displayName: "Léa", glyph: null } },
    { id: "tom", connectedAt: "2026-10-12T08:30:00+00:00", peer: { displayName: " ", glyph: null } },
  ]

  it("follows the ids, names the unnamed, and leaves out who is unknown", () => {
    expect(faceNames(["tom", "gone", "lea"], connections, "Someone")).toEqual(["Someone", "Léa"])
  })
})

describe("stackLabel", () => {
  it("lists the names, then how many are left", () => {
    expect(stackLabel(["Léa", "Tom", "Inès"], 2)).toBe("Léa, Tom, Inès +2")
    expect(stackLabel(["Léa", "Tom", "Inès"], 0)).toBe("Léa, Tom, Inès")
  })
})

describe("foldedFaces", () => {
  it("shows three of three, and two then a count past that", () => {
    expect(foldedFaces("people", ALL.slice(0, 2))).toEqual({ ids: ["lea", "tom"], more: 0 })
    expect(foldedFaces("people", ALL.slice(0, 3))).toEqual({ ids: ["lea", "tom", "ines"], more: 0 })
    expect(foldedFaces("people", ALL)).toEqual({ ids: ["lea", "tom"], more: 6 })
  })

  it("shows no one at another level", () => {
    expect(foldedFaces("connections", ALL)).toEqual({ ids: [], more: 0 })
    expect(foldedFaces("secret", ["lea"])).toEqual({ ids: [], more: 0 })
  })
})

describe("orderSuggestions", () => {
  const connections: Connection[] = ["noa", "lea", "tom"].map((id) => ({
    id,
    connectedAt: "2026-10-12T08:30:00+00:00",
    peer: { displayName: id, glyph: null },
  }))

  it("falls back to the connections' own order, newest first", () => {
    expect(orderSuggestions(null, connections)).toEqual(["noa", "lea", "tom"])
  })

  it("keeps the server's order, without anyone no longer connected", () => {
    expect(orderSuggestions(["tom", "gone", "lea"], connections)).toEqual(["tom", "lea"])
  })
})

describe("suggestAgain", () => {
  const shown = ["lea", "tom", "max"]
  const again = (picked: string[], next: string[]) => {
    const level = picked.length > 0 ? "people" : "secret"
    return faces(level, picked, ALL, suggestAgain(shown, next, picked)).filter((name) => ALL.includes(name.replace("+", "")))
  }

  it("puts the new best guess first when nobody is picked", () => {
    expect(again([], ["ines", "lea", "tom"])).toEqual(["ines", "lea"])
  })

  it("keeps whoever is picked, where they are", () => {
    expect(again(["lea"], ["ines", "tom", "lea"])).toEqual(["lea+", "ines"])
    expect(again(["tom"], ["ines", "tom", "lea"])).toEqual(["ines", "tom+"])
    expect(again(["lea", "tom"], ["ines", "tom", "lea"])).toEqual(["lea+", "tom+"])
    // Picked from the list, so drawn first though never suggested.
    expect(again(["zoe"], ["ines", "zoe", "lea"])).toEqual(["zoe+", "ines"])
  })

  it("never picks anyone, and drops nobody from the answer", () => {
    expect(suggestAgain(shown, ["ines", "tom"], [])).toEqual(["ines", "tom"])
    expect([...suggestAgain(shown, ["ines", "tom", "lea"], ["tom"])].sort()).toEqual(["ines", "lea", "tom"])
  })
})

describe("serverAnswerAgain", () => {
  const people = (...ids: string[]): Connection[] =>
    ids.map((id) => ({ id, connectedAt: "", peer: { displayName: id, glyph: null } }))

  it("keeps the whole answer while the connections are not read, for when they are", () => {
    const ids = serverAnswerAgain(["lea"], ["tom", "lea"], [], [])
    expect(orderSuggestions(ids, people("lea", "tom"))).toEqual(["tom", "lea"])
  })

  it("keeps someone picked in their place, and those not known yet after them", () => {
    expect(serverAnswerAgain(["gone", "lea", "tom"], ["gone", "ines", "tom", "lea"], people("lea", "tom", "ines"), ["lea"])).toEqual([
      "lea", "ines", "tom", "gone",
    ])
  })
})
