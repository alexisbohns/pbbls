import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { momentSharing, ONLY_ME } from "@/lib/data/moment-sharing"
import { MomentWriteError, SharingUnconfirmedError } from "@/lib/data/moment-write-error"
import type { Moment, MomentSharing } from "@/lib/types"
import {
  pendingShares,
  pendingWords,
  retryPendingShare,
  shareAfterSaving,
  shareWithout,
  showMoment,
  showOneMore,
  showsPending,
  unsentFailure,
} from "./pending-share"

const people = (...connectionIds: string[]): MomentSharing => ({ level: "people", connectionIds, photosShared: true })
const refusal = (message: string) => new MomentWriteError("set_moment_audience", { message, code: "P0001" })

beforeEach(() => vi.spyOn(console, "error").mockImplementation(() => {}))
afterEach(() => {
  pendingShares.clear("m1")
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe("pendingShares", () => {
  it("holds a failed share until it is cleared, and says when it changes", () => {
    const heard = vi.fn()
    const stop = pendingShares.subscribe(heard)
    const pending = { sharing: people("lea"), failure: "refused" as const }
    pendingShares.set("m1", pending)
    expect(pendingShares.get("m1")).toBe(pending)
    pendingShares.clear("m1")
    expect(pendingShares.get("m1")).toBeUndefined()
    expect(heard).toHaveBeenCalledTimes(2)
    // Nothing to clear is no change.
    pendingShares.clear("m1")
    expect(heard).toHaveBeenCalledTimes(2)
    stop()
    pendingShares.set("m1", pending)
    expect(heard).toHaveBeenCalledTimes(2)
  })

  it("stays in memory", () => {
    const storage = () => {
      throw new Error("storage was touched")
    }
    const trap = new Proxy({}, { get: storage })
    vi.stubGlobal("localStorage", trap)
    vi.stubGlobal("sessionStorage", trap)
    pendingShares.set("m1", { sharing: people("lea"), failure: "failed" })
    expect(pendingShares.get("m1")?.failure).toBe("failed")
    pendingShares.clear("m1")
  })
})

describe("shareWithout", () => {
  it("drops whoever is gone, and nobody is added", () => {
    expect(shareWithout(people("lea", "tom"), ["tom", "zoe"])).toEqual(people("tom"))
  })

  it("is nothing when nobody is left, never everybody", () => {
    expect(shareWithout(people("lea"), ["tom"])).toBeNull()
    expect(shareWithout(people("lea"), [])).toBeNull()
  })

  it("leaves a level that names nobody as it is", () => {
    const all: MomentSharing = { level: "connections", connectionIds: [], photosShared: false }
    expect(shareWithout(all, [])).toEqual(all)
  })
})

describe("showsPending", () => {
  const at = (sharing: MomentSharing | null) => ({ sharing }) as unknown as Moment
  const pending = { sharing: people("lea"), failure: "failed" as const }

  it("speaks only while the moment is still at Me", () => {
    expect(showsPending(pending, at(null))).toBe(true)
    expect(showsPending(pending, at({ level: "secret", connectionIds: [], photosShared: false }))).toBe(true)
    expect(showsPending(pending, at(people("tom")))).toBe(false)
    expect(showsPending(undefined, at(null))).toBe(false)
  })

  it("for one more person, shows at every level that leaves them out", () => {
    const pending = { sharing: people("tom"), failure: "failed" as const, adds: { connectionId: "tom", name: "Tom" } }
    for (const sharing of [null, ONLY_ME, people("lea")]) expect(showsPending(pending, at(sharing))).toBe(true)
    for (const sharing of [people("lea", "tom"), momentSharing("connections"), momentSharing("public")]) {
      expect(showsPending(pending, at(sharing))).toBe(false)
    }
  })
})

describe("pendingWords", () => {
  it("names who cannot see it yet", () => {
    expect(pendingWords({ sharing: people("lea"), failure: "refused" }, ["Léa"])).toEqual({
      key: "one",
      values: { name: "Léa" },
    })
    expect(pendingWords({ sharing: people("a", "b", "c"), failure: "failed" }, [])).toEqual({
      key: "many",
      values: { count: 3 },
    })
  })

  it("falls back on the names it was asked with while the connections are unknown", () => {
    const pending = { sharing: people("lea"), failure: "failed" as const, names: ["Léa"] }
    expect(pendingWords(pending, null)).toEqual({ key: "one", values: { name: "Léa" } })
    // Known, and she is not among them: she is counted, as before.
    expect(pendingWords(pending, [])).toEqual({ key: "many", values: { count: 1 } })
    expect(pendingWords({ sharing: people("lea"), failure: "failed" }, null)).toEqual({ key: "many", values: { count: 1 } })
  })

  it("claims nothing after a lost answer", () => {
    expect(pendingWords({ sharing: people("lea"), failure: "unconfirmed" }, ["Léa"])).toEqual({ key: "unchecked" })
  })
})

describe("one more person", () => {
  const adds = { connectionId: "tom", name: "Tom" }

  it("says only who does not see it, never that the moment is kept for you", () => {
    const pending = { sharing: people("lea", "tom"), names: ["Tom"], adds }
    expect(pendingWords({ ...pending, failure: "refused" }, ["Léa", "Tom"])).toEqual({
      key: "added",
      values: { name: "Tom" },
    })
    expect(pendingWords({ ...pending, failure: "unconfirmed" }, null)).toEqual({ key: "unchecked" })
  })

  it("remembers whom a failed Show was to add, through a failed Retry too", async () => {
    for (let press = 0; press < 2; press++) {
      const outcome = await showOneMore("m1", adds, async () => {
        throw refusal("no")
      })
      expect(outcome).toEqual({ kind: "failed", failure: "refused", personGone: false })
      expect(pendingShares.get("m1")).toMatchObject({ adds, failure: "refused" })
    }
  })

  it("is not unsure when only the read failed, unless an earlier answer was lost", async () => {
    const offline = async () => {
      throw new Error("timed out")
    }
    expect(await showOneMore("m1", adds, offline)).toMatchObject({ failure: "failed" })
    await showOneMore("m1", adds, async () => {
      throw new SharingUnconfirmedError()
    })
    expect(await showOneMore("m1", adds, offline)).toMatchObject({ failure: "unconfirmed" })
  })

  it("forgets the failure once answered, and says how", async () => {
    for (const [kind, told] of [["shared", "shared"], ["seen", "none"], ["notConnected", "notConnected"], ["sheet", "sheet"]] as const) {
      pendingShares.set("m1", { sharing: people("tom"), failure: "failed", adds })
      expect((await showOneMore("m1", adds, async () => kind)).kind).toBe(told)
      expect(pendingShares.get("m1")).toBeUndefined()
    }
  })

  it("has nothing to retry on a moment that is gone", async () => {
    const outcome = await showOneMore("m1", adds, async () => {
      throw refusal("moment_not_found")
    })
    expect(outcome).toEqual({ kind: "gone" })
    expect(pendingShares.get("m1")).toBeUndefined()
  })
})

describe("retryPendingShare", () => {
  const pend = (sharing: MomentSharing, failure: "refused" | "failed" | "unconfirmed" = "failed") =>
    pendingShares.set("m1", { sharing, failure })

  it("shares what was asked, and forgets it", async () => {
    pend(people("lea"))
    const share = vi.fn(async () => {})
    await expect(retryPendingShare("m1", { knownIds: ["lea"], share })).resolves.toEqual({
      kind: "shared",
      fewer: false,
    })
    expect(share).toHaveBeenCalledWith(people("lea"))
    expect(pendingShares.get("m1")).toBeUndefined()
  })

  it("leaves out someone no longer a connection, and says so", async () => {
    pend(people("lea", "tom"))
    const share = vi.fn(async () => {})
    await expect(retryPendingShare("m1", { knownIds: ["tom"], share })).resolves.toEqual({
      kind: "shared",
      fewer: true,
    })
    expect(share).toHaveBeenCalledWith(people("tom"))
  })

  it("sends nothing when nobody is left", async () => {
    pend(people("lea"))
    const share = vi.fn(async () => {})
    await expect(retryPendingShare("m1", { knownIds: ["tom"], share })).resolves.toEqual({ kind: "onlyMe" })
    expect(share).not.toHaveBeenCalled()
    expect(pendingShares.get("m1")).toBeUndefined()
  })

  it("sends the choice as it is while the connections are unknown", async () => {
    pend(people("lea"))
    const share = vi.fn(async () => {})
    await retryPendingShare("m1", { knownIds: null, share })
    expect(share).toHaveBeenCalledWith(people("lea"))
  })

  it("keeps the whole choice after another failure, and reports a person gone", async () => {
    pend(people("lea", "tom"))
    const share = vi.fn(async () => {
      throw refusal("connection_not_found")
    })
    await expect(retryPendingShare("m1", { knownIds: null, share })).resolves.toEqual({
      kind: "failed",
      failure: "refused",
      personGone: true,
    })
    expect(pendingShares.get("m1")).toEqual({ sharing: people("lea", "tom"), failure: "refused" })
  })

  it("stays unsure once an answer was lost", async () => {
    pend(people("lea"))
    const share = vi.fn(async () => {
      throw new SharingUnconfirmedError()
    })
    await retryPendingShare("m1", { knownIds: ["lea"], share })
    share.mockImplementation(async () => {
      throw refusal("no")
    })
    await expect(retryPendingShare("m1", { knownIds: ["lea"], share })).resolves.toMatchObject({
      failure: "unconfirmed",
    })
    expect(pendingShares.get("m1")?.failure).toBe("unconfirmed")
  })

  it("forgets the share of a moment that is gone", async () => {
    pend(people("lea"))
    const share = vi.fn(async () => {
      throw refusal("moment_not_found")
    })
    await expect(retryPendingShare("m1", { knownIds: ["lea"], share })).resolves.toEqual({ kind: "gone" })
    expect(pendingShares.get("m1")).toBeUndefined()
  })

  it("does nothing when nothing is pending", async () => {
    const share = vi.fn(async () => {})
    await expect(retryPendingShare("m1", { knownIds: [], share })).resolves.toEqual({ kind: "none" })
    expect(share).not.toHaveBeenCalled()
  })
})

describe("showMoment", () => {
  it("shares what was asked, and forgets an older failure", async () => {
    pendingShares.set("m1", { sharing: people("tom"), failure: "refused" })
    const share = vi.fn(async () => {})
    await expect(showMoment("m1", people("lea"), share)).resolves.toEqual({ kind: "shared", fewer: false })
    expect(share).toHaveBeenCalledExactlyOnceWith(people("lea"))
    expect(pendingShares.get("m1")).toBeUndefined()
  })

  it("keeps a failed one for Retry", async () => {
    const outcome = await showMoment("m1", people("lea"), async () => {
      throw refusal("connection_not_found")
    })
    expect(outcome).toEqual({ kind: "failed", failure: "refused", personGone: true })
    expect(pendingShares.get("m1")).toEqual({ sharing: people("lea"), failure: "refused" })
  })

  it("remembers the names, through a failed Retry too", async () => {
    const offline = async () => {
      throw new Error("offline")
    }
    await showMoment("m1", people("lea"), offline, ["Léa"])
    expect(pendingShares.get("m1")?.names).toEqual(["Léa"])
    await retryPendingShare("m1", { knownIds: null, share: offline })
    expect(pendingShares.get("m1")?.names).toEqual(["Léa"])
  })

  it("stays unsure once an answer was lost, whoever is asked next", async () => {
    await showMoment("m1", people("lea"), async () => {
      throw new SharingUnconfirmedError()
    })
    await showMoment("m1", people("tom"), async () => {
      throw refusal("connection_not_found")
    })
    expect(pendingShares.get("m1")).toEqual({ sharing: people("tom"), failure: "unconfirmed" })
  })

  it("has nothing to retry on a moment that is gone", async () => {
    const outcome = await showMoment("m1", people("lea"), async () => {
      throw refusal("moment_not_found")
    })
    expect(outcome).toEqual({ kind: "gone" })
    expect(pendingShares.get("m1")).toBeUndefined()
  })
})

describe("shareAfterSaving", () => {
  it("sends the share only once the text is saved", async () => {
    const order: string[] = []
    let saved: (ok: boolean) => void = () => {}
    const flush = () => new Promise<boolean>((resolve) => (saved = resolve)).finally(() => order.push("saved"))
    const send = async () => {
      order.push("sent")
      return { kind: "shared", fewer: false } as const
    }
    const outcome = shareAfterSaving(flush, send)
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(order).toEqual([])
    saved(true)
    await expect(outcome).resolves.toEqual({ kind: "shared", fewer: false })
    expect(order).toEqual(["saved", "sent"])
  })

  it("sends nothing when the text could not be saved", async () => {
    const send = vi.fn(async () => ({ kind: "shared", fewer: false }) as const)
    await expect(shareAfterSaving(async () => false, send)).resolves.toEqual({ kind: "unsaved" })
    expect(send).not.toHaveBeenCalled()
  })
})

describe("unsentFailure", () => {
  it("proves the moment stayed private when no share was ever tried", () => {
    expect(unsentFailure("m1")).toBe("refused")
  })

  it("claims no more than the share before it", () => {
    pendingShares.set("m1", { sharing: people("lea"), failure: "unconfirmed" })
    expect(unsentFailure("m1")).toBe("unconfirmed")
    pendingShares.set("m1", { sharing: people("lea"), failure: "failed" })
    expect(unsentFailure("m1")).toBe("failed")
  })
})
