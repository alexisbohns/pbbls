import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { showToOne } from "@/lib/sharing/show-to-one"
import type { Connection } from "@/lib/types"
import { momentSharing, ONLY_ME } from "./moment-sharing"
import { momentErrorKey, shareFailureOf } from "./moment-write-error"
import { SupabaseProvider } from "./supabase-provider"

// Against a real supabase-js client: the page loaded one sharing, the server
// answers another at the press, as after a change on the phone.
const MOMENT = "daa2a992-16d1-459a-90d0-e3d42fb863a9"
const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"
const TOM = "0b0e8f4e-7a51-4f0e-9d3b-1f1c6d1f0a11"
const MAX = "9c1d4a52-6f0b-4f57-8d0e-2f4b7a3c5e22"
const person = (id: string): Connection => ({ id, connectedAt: "", peer: { displayName: id, glyph: null } })
const ALL = [person(LEA), person(TOM), person(MAX)]

const SNAP = [{ id: "5f0c1a52-3a53-4c4e-8f0e-0d9a6f1b2c3d", storage_path: "alice/s1", sort_order: 0 }]
const row = (audience: string, ids: string[], photos: boolean, snaps: unknown[] = SNAP) => ({
  id: MOMENT,
  name: "Coffee",
  happened_at: "2026-10-12T08:30:00+00:00",
  snaps,
  pebble: null,
  audience,
  audience_connection_ids: ids,
  photos_shared: photos,
})
const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } })

/** The page holds Léa, with the photo; `read` is what the server says at the press. */
async function pressShow(read: () => Response | Promise<Response>, { snaps = SNAP as unknown[], known = ALL as Connection[] | null } = {}) {
  const writes: unknown[] = []
  let loaded = false
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input)
        if (url.includes("/rpc/set_moment_audience")) {
          writes.push(JSON.parse(String(init?.body)))
          return new Response(null, { status: 204 })
        }
        if (!url.includes("v_moments_full")) return json([])
        return loaded ? read() : json([row("people", [LEA], true, snaps)])
      },
    },
  })
  const provider = new SupabaseProvider("alice", client)
  await provider.loadFromSupabase()
  loaded = true
  const answer = showToOne(provider, MOMENT, TOM, known)
  return { answer, writes, saved: () => provider.getStore().moments[0].sharing }
}

describe("showToOne", () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it("joins those the server says see it, not those the page remembers", async () => {
    const { answer, writes } = await pressShow(() => json([row("people", [MAX], false)]))
    expect(await answer).toBe("shared")
    expect(writes).toEqual([{ p_moment_id: MOMENT, p_audience: "people", p_connection_ids: [TOM, MAX], p_share_photos: false }])
  })

  it("keeps a moment taken back to Only me from those it was taken from", async () => {
    const withPhoto = await pressShow(() => json([row("secret", [], false)]))
    expect(await withPhoto.answer).toBe("sheet")
    expect(withPhoto.writes).toEqual([])
    // The sheet starts from there.
    expect(withPhoto.saved()).toEqual(ONLY_ME)

    const text = await pressShow(() => json([row("secret", [], false, [])]), { snaps: [] })
    expect(await text.answer).toBe("shared")
    expect(text.writes).toMatchObject([{ p_audience: "people", p_connection_ids: [TOM] }])
  })

  it("never narrows a moment made wider since", async () => {
    for (const level of ["public", "connections"] as const) {
      const { answer, writes, saved } = await pressShow(() => json([row(level, [], true)]))
      expect(await answer).toBe("seen")
      expect(writes).toEqual([])
      expect(saved()).toEqual(momentSharing(level, [], true))
    }
  })

  it("writes nothing for someone no longer a connection", async () => {
    const { answer, writes } = await pressShow(() => json([row("people", [LEA], true)]), { known: [person(LEA)] })
    expect(await answer).toBe("notConnected")
    expect(writes).toEqual([])
  })

  it("writes nothing when the read fails, or says a level it does not know, and is sure of it", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    for (const read of [() => json({ message: "boom" }, 500), () => json([row("friends", [], false)])]) {
      const { answer, writes, saved } = await pressShow(read)
      const err = await answer.catch((e: unknown) => e)
      expect(err).toBeInstanceOf(Error)
      expect(shareFailureOf(err)).not.toBe("unconfirmed")
      expect(writes).toEqual([])
      expect(saved()).toEqual(momentSharing("people", [LEA], true))
    }
  })

  it("stops waiting for the read after 10 seconds", async () => {
    const read = vi.fn(() => new Promise<Response>(() => {}))
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] })
    const { answer, writes } = await pressShow(read)
    const failed = answer.catch((e: unknown) => e)
    await vi.advanceTimersByTimeAsync(10_001)
    expect(shareFailureOf(await failed)).toBe("failed")
    expect(read).toHaveBeenCalled()
    expect(writes).toEqual([])
  })

  it("says a moment that is gone is gone", async () => {
    const { answer, writes } = await pressShow(() => json([]))
    expect(momentErrorKey(await answer.catch((e: unknown) => e))).toBe("momentNotFound")
    expect(writes).toEqual([])
  })
})
