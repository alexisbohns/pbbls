import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { WEB_MOMENTS_WITH_PEOPLE } from "./__fixtures__/moments-captured"
import { momentErrorKey } from "./moment-write-error"
import { SupabaseProvider } from "./supabase-provider"

// Who was there, against a real supabase-js client whose fetch records the
// request and answers what PostgREST would: the seam is the HTTP body.
type Seen = { url: string; body: unknown }

const BARE = "847f4ab7-ce89-4cce-b643-195f864743c4"
const DONE = "c2f6ce1b-d736-4a6c-b289-da07eebaf220"
const LEA = "83a4489c-b437-4d2d-b7ea-20deabcc463b"
const TOM = "a1a2085e-59bb-4920-9a97-6f5a08333ea0"

function providerAnswering(answer: (url: string) => { status: number; body: string }) {
  const seen: Seen[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = decodeURIComponent(String(input))
        seen.push({ url, body: typeof init?.body === "string" ? JSON.parse(init.body) : null })
        const { status, body } = answer(url)
        return new Response(status === 204 ? null : body, { status, headers: { "Content-Type": "application/json" } })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

const loadThen = (rpc: { status: number; body: string }) => (url: string) =>
  url.includes("/rpc/")
    ? rpc
    : { status: 200, body: url.includes("v_moments_full") ? WEB_MOMENTS_WITH_PEOPLE : "[]" }

const people = (provider: SupabaseProvider, id: string) => {
  const m = provider.getStore().moments.find((x) => x.id === id)
  return { moment: m?.soul_ids, pebble: m?.pebble?.soul_ids }
}

describe("who was there", () => {
  afterEach(() => vi.restoreAllMocks())

  it("loads each moment with its people", async () => {
    const { provider, seen } = providerAnswering(loadThen({ status: 204, body: "" }))
    await provider.loadFromSupabase()
    expect(people(provider, BARE)).toEqual({ moment: [LEA, TOM], pebble: undefined })
    expect(seen.find((s) => s.url.includes("v_moments_full"))?.url).toContain("photos_shared,souls")
  })

  it("sends the whole set, lowercased, and patches a bare moment with one request", async () => {
    const { provider, seen } = providerAnswering(loadThen({ status: 204, body: "" }))
    await provider.loadFromSupabase()
    const before = seen.length
    await provider.setMomentSouls(BARE.toUpperCase(), [TOM.toUpperCase()])
    expect(seen.slice(before)).toEqual([
      {
        url: expect.stringContaining("/rest/v1/rpc/set_moment_souls"),
        body: { p_moment_id: BARE, p_soul_ids: [TOM] },
      },
    ])
    expect(people(provider, BARE)).toEqual({ moment: [TOM], pebble: undefined })
    expect(people(provider, DONE).moment).toEqual([LEA, TOM])
  })

  it("reloads after writing on a pebble, so its karma follows", async () => {
    let written = false
    // The view's shape: people are `{id, name}` objects, on the moment and its pebble.
    const rows: { id: string; souls: { id: string }[]; pebble: { souls?: { id: string }[] } | null }[] =
      JSON.parse(WEB_MOMENTS_WITH_PEOPLE)
    const only = [{ id: TOM, name: "Tom" }]
    const after = JSON.stringify(
      rows.map((r) => (r.id === DONE ? { ...r, souls: only, pebble: { ...r.pebble, souls: only } } : r)),
    )
    const { provider, seen } = providerAnswering((url) => {
      if (url.includes("/rpc/")) {
        written = true
        return { status: 204, body: "" }
      }
      if (url.includes("v_moments_full")) return { status: 200, body: written ? after : WEB_MOMENTS_WITH_PEOPLE }
      if (url.includes("v_karma_summary")) {
        return { status: 200, body: JSON.stringify({ total_karma: written ? 12 : 9, pebbles_count: 1 }) }
      }
      return { status: 200, body: "[]" }
    })
    await provider.loadFromSupabase()
    expect(provider.getStore().karma).toBe(9)
    const before = seen.length
    await provider.setMomentSouls(DONE.toUpperCase(), [TOM.toUpperCase()])
    const [write, ...reload] = seen.slice(before)
    expect(write).toEqual({
      url: expect.stringContaining("/rest/v1/rpc/set_moment_souls"),
      body: { p_moment_id: DONE, p_soul_ids: [TOM] },
    })
    expect(reload.filter((s) => s.url.includes("/rpc/"))).toEqual([])
    expect(reload.some((s) => s.url.includes("v_karma_summary"))).toBe(true)
    expect(provider.getStore().karma).toBe(12)
    expect(people(provider, DONE)).toEqual({ moment: [TOM], pebble: [TOM] })
  })

  it("keeps the save when the reload fails", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    let written = false
    const { provider } = providerAnswering((url) => {
      if (url.includes("/rpc/")) {
        written = true
        return { status: 204, body: "" }
      }
      if (written) return { status: 500, body: JSON.stringify({ message: "down" }) }
      return { status: 200, body: url.includes("v_moments_full") ? WEB_MOMENTS_WITH_PEOPLE : "[]" }
    })
    await provider.loadFromSupabase()
    await provider.setMomentSouls(DONE, [TOM])
    expect(people(provider, DONE)).toEqual({ moment: [TOM], pebble: [TOM] })
  })

  it("leaves the store alone on a refusal", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const refusal = { status: 403, body: JSON.stringify({ code: "42501", message: "soul_not_owned" }) }
    const { provider } = providerAnswering(loadThen(refusal))
    await provider.loadFromSupabase()
    const err = await provider.setMomentSouls(DONE, []).catch((e: unknown) => e)
    expect(momentErrorKey(err)).toBe("soulNotOwned")
    expect(people(provider, DONE)).toEqual({ moment: [LEA, TOM], pebble: [LEA, TOM] })
  })

  it("drops a deleted soul from bare moments too", async () => {
    const { provider } = providerAnswering(loadThen({ status: 204, body: "" }))
    await provider.loadFromSupabase()
    await provider.deleteSoul(LEA)
    expect(people(provider, BARE).moment).toEqual([TOM])
    expect(people(provider, DONE)).toEqual({ moment: [TOM], pebble: [TOM] })
  })
})
