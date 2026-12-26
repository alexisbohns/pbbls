import { createElement } from "react"
import { renderToStaticMarkup } from "react-dom/server"
import { afterEach, describe, expect, it, vi } from "vitest"
import { EMPTY_STORE } from "@/lib/data/data-provider"
import { DataContext, type DataContextValue } from "@/lib/data/provider-context"
import { useMoments } from "@/lib/data/useMoments"
import { pendingShares } from "@/lib/record/pending-share"
import type { MomentSharing } from "@/lib/types"

const sharing: MomentSharing = { level: "connections", connectionIds: [], photosShared: false }

/** The hook's writers, over a provider whose share does what `write` does. */
function writers(write: () => Promise<void>): ReturnType<typeof useMoments> {
  const held: ReturnType<typeof useMoments>[] = []
  function Probe() {
    held.push(useMoments())
    return null
  }
  const value = {
    provider: { setMomentAudience: write, getStore: () => EMPTY_STORE },
    store: EMPTY_STORE,
    setStore: () => {},
    loading: false,
  } as unknown as DataContextValue
  renderToStaticMarkup(createElement(DataContext.Provider, { value }, createElement(Probe)))
  return held[0]
}

afterEach(() => pendingShares.clear("m1"))

describe("a sharing choice that succeeds", () => {
  const pend = () => pendingShares.set("m1", { sharing, failure: "failed" })

  it("settles the moment's pending share, wherever it was made", async () => {
    pend()
    await writers(vi.fn(async () => {})).setMomentAudience("m1", { ...sharing, level: "secret" })
    expect(pendingShares.get("m1")).toBeUndefined()
  })

  it("leaves it when the write fails", async () => {
    pend()
    const failing = writers(async () => {
      throw new Error("offline")
    })
    await expect(failing.setMomentAudience("m1", sharing)).rejects.toThrow("offline")
    expect(pendingShares.get("m1")).toEqual({ sharing, failure: "failed" })
  })
})
