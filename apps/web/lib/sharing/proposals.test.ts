import { describe, expect, it } from "vitest"
import { momentSharing, ONLY_ME } from "@/lib/data/moment-sharing"
import type { Connection, Moment, Soul } from "@/lib/types"
import {
  acceptShow,
  isLinked,
  linkQuestion,
  linkedElsewhere,
  matchingConnection,
  pickToStart,
  showProposals,
} from "./proposals"

const connection = (id: string, displayName: string): Connection => ({
  id,
  connectedAt: "2026-10-04T09:00:00Z",
  peer: { displayName, glyph: null },
})
const soul = (id: string, name: string, connection_id: string | null = null): Soul => ({
  id,
  name,
  glyph_id: "g",
  connection_id,
  created_at: "",
  updated_at: "",
})
const moment = (over: Partial<Moment> = {}): Moment => ({
  id: "m1",
  name: "Le canal",
  description: null,
  happened_at: "2026-12-23T17:52:00Z",
  created_at: "",
  updated_at: "",
  snaps: [],
  instants: [],
  cover: null,
  voice: null,
  sharing: ONLY_ME,
  soul_ids: ["s-tom", "s-ines", "s-max"],
  pebble: null,
  ...over,
})
const PHOTO = { snaps: [{ id: "p1", storage_path: "u/p1", sort_order: 0 }] }

const INES = connection("c-ines", "Inès Moreau")
const TOM = connection("c-tom", "Tom")
const LEA = connection("c-lea", "Léa Martin")

describe("matchingConnection", () => {
  const match = (name: string, connections = [INES, TOM], souls: Soul[] = []) =>
    matchingConnection(name, connections, souls)?.id ?? null

  it.each([
    ["ines", "c-ines"],
    ["Inès Moreau", "c-ines"],
    ["  INÈS   moreau ", "c-ines"],
    // The same accent, typed as two characters.
    ["Ine\u0300s", "c-ines"],
    ["Moreau", null],
    ["In", null],
    ["Inès Dupont", null],
    ["", null],
    ["  ", null],
  ])("reads %j as %s", (name, id) => {
    expect(match(name)).toBe(id)
  })

  it("collapses the spaces of the connection's name too", () => {
    expect(match("inès moreau", [connection("c", " Inès \u00a0 Moreau ")])).toBe("c")
  })

  it("never matches someone with no name", () => {
    expect(match("", [connection("c", "")])).toBeNull()
    expect(match("tom", [connection("c", "  ")])).toBeNull()
  })

  it("leaves out a connection already linked to someone", () => {
    expect(match("Inès", [INES], [soul("s", "Nès", "c-ines")])).toBeNull()
  })

  it("offers nothing when two connections share the first name", () => {
    expect(match("Léa", [LEA, connection("c-lea2", "Léa Petit")])).toBeNull()
    expect(match("Léa", [LEA, connection("c-lea2", "Lea")])).toBeNull()
    // One of them being taken does not make the other the right one.
    expect(match("Léa", [LEA, connection("c-lea2", "Léa Petit")], [soul("s", "Léa M", "c-lea")])).toBeNull()
  })

  it("takes the one full name when several words are typed", () => {
    expect(match("Léa Martin", [LEA, connection("c-lea2", "Léa Petit"), connection("c-lea3", "Léa")])).toBe("c-lea")
    expect(match("Léa Martin", [LEA, connection("c-lea2", "Lea Martin")])).toBeNull()
  })
})

describe("isLinked", () => {
  it("trusts the link while the connections are not known, and not once the connection is missing", () => {
    expect(isLinked(soul("s", "Tom", "c-tom"), null)).toBe(true)
    expect(isLinked(soul("s", "Tom", "c-tom"), [TOM])).toBe(true)
    expect(isLinked(soul("s", "Tom", "c-tom"), [LEA])).toBe(false)
    expect(isLinked(soul("s", "Tom"), null)).toBe(false)
  })
})

describe("linkedElsewhere", () => {
  it("names the other person a connection is, never this one", () => {
    const souls = [soul("s-tom", "Tom", "c-tom"), soul("s-lea", "Léa")]
    expect(linkedElsewhere("c-tom", "s-lea", souls)?.name).toBe("Tom")
    expect(linkedElsewhere("c-tom", "s-tom", souls)).toBeNull()
    expect(linkedElsewhere("c-lea", "s-tom", souls)).toBeNull()
  })
})

describe("linkQuestion", () => {
  const SOULS = [soul("s-tom", "Tom"), soul("s-ines", "Inès"), soul("s-max", "Max")]
  const ask = (over: Partial<Parameters<typeof linkQuestion>[0]> = {}) => {
    const question = linkQuestion({
      before: [],
      staged: ["s-tom", "s-ines", "s-max"],
      souls: SOULS,
      connections: [INES, TOM],
      isDeclined: () => false,
      ...over,
    })
    return question && [question.soul.id, question.connection.id]
  }

  it("asks for the latest picked first, one at a time", () => {
    expect(ask()).toEqual(["s-ines", "c-ines"])
    expect(ask({ isDeclined: (s, c) => s === "s-ines" && c === "c-ines" })).toEqual(["s-tom", "c-tom"])
    expect(ask({ isDeclined: () => true })).toBeNull()
  })

  it("asks nothing of those already there, unpicked, or linked", () => {
    expect(ask({ before: ["s-ines"] })).toEqual(["s-tom", "c-tom"])
    expect(ask({ staged: ["s-max"] })).toBeNull()
    expect(ask({ souls: [soul("s-tom", "Tom", "c-tom"), soul("s-ines", "Inès", "c-ines")] })).toBeNull()
  })

  it("asks nothing while the connections are not known", () => {
    expect(ask({ connections: null })).toBeNull()
  })

  it("asks of someone whose connection is gone, for the one they are now", () => {
    expect(ask({ souls: [soul("s-tom", "Tom", "c-old")] })).toEqual(["s-tom", "c-tom"])
  })
})

describe("showProposals", () => {
  const SOULS = [soul("s-tom", "Tom", "c-tom"), soul("s-ines", "Inès", "c-ines"), soul("s-max", "Max")]
  const propose = (added: string[], over: Partial<Moment> = {}, connections = [INES, TOM]) =>
    showProposals(added, SOULS, connections, moment(over)).map((p) => p.connectionId)

  it("keeps the order of adding, and leaves out who is not linked", () => {
    expect(propose(["s-tom", "s-max", "s-ines"])).toEqual(["c-tom", "c-ines"])
    expect(propose(["s-ines", "s-tom"])).toEqual(["c-ines", "c-tom"])
    expect(propose(["s-max", "s-unknown"])).toEqual([])
  })

  it("asks nothing when they can already see it", () => {
    expect(propose(["s-tom", "s-ines"], { sharing: momentSharing("people", ["c-tom"]) })).toEqual(["c-ines"])
    expect(propose(["s-tom"], { sharing: momentSharing("connections") })).toEqual([])
    expect(propose(["s-tom"], { sharing: momentSharing("public") })).toEqual([])
  })

  it("asks nothing for a connection that is gone, or at an unknown level", () => {
    expect(propose(["s-tom"], {}, [INES])).toEqual([])
    expect(propose(["s-tom"], { sharing: null })).toEqual([])
  })

  it("asks nothing for someone no longer noted on the moment", () => {
    expect(propose(["s-tom"], { soul_ids: ["s-ines"] })).toEqual([])
  })

  it("asks nothing when there is nothing they could read or see", () => {
    expect(propose(["s-tom"], { name: null })).toEqual([])
    expect(propose(["s-tom"], { name: " ", description: "\n" })).toEqual([])
    expect(propose(["s-tom"], { name: null, voice: {} as Moment["voice"] })).toEqual([])
    expect(propose(["s-tom"], { name: null, description: "La lumière" })).toEqual(["c-tom"])
    // At Me the photo is still a question; once answered no, it stays private.
    expect(propose(["s-tom"], { name: null, ...PHOTO })).toEqual(["c-tom"])
    expect(propose(["s-tom"], { name: null, ...PHOTO, sharing: momentSharing("people", ["c-ines"], false) })).toEqual([])
    expect(propose(["s-tom"], { name: null, ...PHOTO, sharing: momentSharing("people", ["c-ines"], true) })).toEqual(["c-tom"])
  })
})

describe("acceptShow", () => {
  const ALL = [INES, TOM, LEA]
  const accept = (over: Partial<Moment> = {}, connections = ALL) => {
    const { sharing, ...rest } = moment(over)
    return acceptShow({ ...rest, sharing: sharing ?? ONLY_ME }, "c-tom", connections)
  }

  it("shares with them alone at Me, with no photo", () => {
    expect(accept()).toEqual({ kind: "share", sharing: momentSharing("people", ["c-tom"], false) })
  })

  it("leaves a photo to the sharing sheet at Me", () => {
    expect(accept(PHOTO)).toEqual({ kind: "sheet", connectionId: "c-tom" })
  })

  it("joins the people already chosen, and the photo's answer stands", () => {
    for (const photo of [true, false]) {
      expect(accept({ ...PHOTO, sharing: momentSharing("people", ["c-lea"], photo) })).toEqual({
        kind: "share",
        sharing: momentSharing("people", ["c-lea", "c-tom"], photo),
      })
    }
  })

  it("does not send someone who is gone: the server would refuse everyone", () => {
    expect(accept({ sharing: momentSharing("people", ["c-lea", "c-gone"]) })).toEqual({
      kind: "share",
      sharing: momentSharing("people", ["c-lea", "c-tom"]),
    })
  })

  it("leaves nobody out while the connections are not known", () => {
    const sharing = momentSharing("people", ["c-lea", "c-old"])
    expect(acceptShow({ ...moment(), sharing }, "c-tom", null)).toEqual({
      kind: "share",
      sharing: momentSharing("people", ["c-lea", "c-old", "c-tom"]),
    })
  })

  // Sharing with "people" from here would take it away from everyone else.
  it("sends nothing once they can see it", () => {
    for (const sharing of [momentSharing("connections"), momentSharing("public"), momentSharing("people", ["c-tom"])]) {
      expect(accept({ sharing })).toEqual({ kind: "seen" })
    }
    // Anyone with the link, connected or not.
    expect(accept({ sharing: momentSharing("public") }, [LEA])).toEqual({ kind: "seen" })
  })

  it("tells someone no longer a connection from someone who sees it", () => {
    for (const sharing of [ONLY_ME, momentSharing("connections"), momentSharing("people", ["c-tom"])]) {
      expect(accept({ sharing }, [LEA])).toEqual({ kind: "notConnected" })
    }
  })

  it("leaves a photo made private meanwhile, with nothing else to see, to the sharing sheet", () => {
    const sharing = momentSharing("people", ["c-lea"], false)
    expect(accept({ ...PHOTO, name: null, sharing })).toEqual({ kind: "sheet", connectionId: "c-tom" })
  })
})

describe("pickToStart", () => {
  it("adds the person to those already chosen", () => {
    expect(pickToStart(ONLY_ME, "c-tom")).toEqual({ level: "people", connectionIds: ["c-tom"] })
    expect(pickToStart(momentSharing("people", ["c-lea"]), "c-tom")).toEqual({ level: "people", connectionIds: ["c-lea", "c-tom"] })
    expect(pickToStart(momentSharing("people", ["c-tom"]), "c-tom")).toEqual({ level: "people", connectionIds: ["c-tom"] })
  })

  it("never narrows a wider sharing, and starts on what is saved with no pick", () => {
    expect(pickToStart(momentSharing("connections"), "c-tom")).toBeNull()
    expect(pickToStart(momentSharing("public"), "c-tom")).toBeNull()
    expect(pickToStart(ONLY_ME, undefined)).toBeNull()
  })
})
