import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { momentSharing } from "./moment-sharing"
import { momentErrorKey, shareFailureOf } from "./moment-write-error"
import { SupabaseProvider } from "./supabase-provider"

// Who sees a moment, against a real supabase-js client whose fetch records the
// request and answers what PostgREST would: the seam is the HTTP body.
type Seen = { url: string; body: unknown }

const MOMENT = "daa2a992-16d1-459a-90d0-e3d42fb863a9"
const LEA = "57d15e67-afef-43f7-b467-e823aa2e8084"
const ROW = `{"id":"${MOMENT}","name":"Coffee","happened_at":"2026-10-12T08:30:00+00:00","snaps":[],"pebble":null,"audience":"connections","audience_connection_ids":[],"photos_shared":false}`

type Answer = { status: number; body: string }

function providerAnswering(answer: (url: string) => Answer | Promise<Answer>) {
  const seen: Seen[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = decodeURIComponent(String(input))
        seen.push({ url, body: typeof init?.body === "string" ? JSON.parse(init.body) : null })
        const { status, body } = await answer(url)
        return new Response(status === 204 ? null : body, { status, headers: { "Content-Type": "application/json" } })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

const loadThen = (rpc: { status: number; body: string }) => (url: string) =>
  url.includes("/rpc/") ? rpc : { status: 200, body: url.includes("v_moments_full") ? `[${ROW}]` : "[]" }

describe("who sees a moment", () => {
  afterEach(() => vi.restoreAllMocks())

  it("loads each moment with its audience", async () => {
    const { provider, seen } = providerAnswering(loadThen({ status: 204, body: "" }))
    const store = await provider.loadFromSupabase()
    expect(store.moments[0].sharing).toEqual(momentSharing("connections"))
    expect(seen.find((s) => s.url.includes("v_moments_full"))?.url).toContain(
      "audience,audience_connection_ids,photos_shared",
    )
  })

  it("writes the choice whole, and the store follows without a reload", async () => {
    const { provider, seen } = providerAnswering(loadThen({ status: 204, body: "" }))
    await provider.loadFromSupabase()
    const before = seen.length
    const sharing = momentSharing("people", [LEA], true)
    await provider.setMomentAudience(MOMENT, sharing)
    expect(seen.slice(before)).toEqual([
      {
        url: expect.stringContaining("/rest/v1/rpc/set_moment_audience"),
        body: { p_moment_id: MOMENT, p_audience: "people", p_connection_ids: [LEA], p_share_photos: true },
      },
    ])
    expect(provider.getStore().moments[0].sharing).toEqual(sharing)
  })

  it("keeps the audience on a refusal, and tells a person who is gone from a moment that is", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const gone = (message: string) => ({ status: 400, body: JSON.stringify({ code: "P0002", message }) })
    const { provider } = providerAnswering(loadThen(gone("connection_not_found")))
    await provider.loadFromSupabase()
    const err = await provider.setMomentAudience(MOMENT, momentSharing("people", [LEA])).catch((e: unknown) => e)
    expect(momentErrorKey(err)).toBe("personGone")
    expect(provider.getStore().moments[0].sharing).toEqual(momentSharing("connections"))

    const other = providerAnswering(loadThen(gone("moment_not_found"))).provider
    const missing = await other.setMomentAudience(MOMENT, momentSharing("public")).catch((e: unknown) => e)
    expect(momentErrorKey(missing)).toBe("momentNotFound")
  })

  // fetch throwing is a lost answer: supabase-js reports it with no server code.
  const lostAnswer = (read: () => Answer | Promise<Answer>) =>
    providerAnswering((url) => {
      if (url.includes("/rpc/")) throw new TypeError("fetch failed")
      return url.includes("eq.") && url.includes("select=id,audience,") ? read() : loadThen({ status: 204, body: "" })(url)
    })
  const reading = (audience: string) => () => ({ status: 200, body: `[${ROW.replace('"connections"', `"${audience}"`)}]` })

  async function shareWith(read: () => Answer | Promise<Answer>) {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const { provider, seen } = lostAnswer(read)
    await provider.loadFromSupabase()
    const result = await provider.setMomentAudience(MOMENT, momentSharing("public")).catch((e: unknown) => e)
    return { provider, seen, result }
  }

  it("takes a refusal for what it is, without reading back", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const { provider, seen } = providerAnswering(
      loadThen({ status: 400, body: JSON.stringify({ code: "P0002", message: "moment_not_found" }) }),
    )
    await provider.loadFromSupabase()
    const before = seen.length
    const err = await provider.setMomentAudience(MOMENT, momentSharing("public")).catch((e: unknown) => e)
    expect(shareFailureOf(err)).toBe("refused")
    expect(seen).toHaveLength(before + 1)
  })

  it("succeeds when the answer was lost but the share went through", async () => {
    const { provider, result } = await shareWith(reading("public"))
    expect(result).toBeUndefined()
    expect(provider.getStore().moments[0].sharing).toEqual(momentSharing("public"))
  })

  it("stays unsure when the read shows another sharing: the write may still land", async () => {
    const { provider, result } = await shareWith(reading("secret"))
    expect(shareFailureOf(result)).toBe("unconfirmed")
    expect(provider.getStore().moments[0].sharing).toEqual(momentSharing("secret"))
  })

  it("says it could not check when the read fails too, and leaves the store alone", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider, result } = await shareWith(() => ({ status: 500, body: `{"message":"boom"}` }))
    expect(shareFailureOf(result)).toBe("unconfirmed")
    expect(momentErrorKey(result)).toBe("generic")
    expect(provider.getStore().moments[0].sharing).toEqual(momentSharing("connections"))
  })

  it("stops waiting for the read after 10 seconds, and stays unsure", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider } = lostAnswer(() => new Promise<Answer>(() => {}))
    await provider.loadFromSupabase()
    vi.useFakeTimers()
    const result = provider.setMomentAudience(MOMENT, momentSharing("public")).catch((e: unknown) => e)
    await vi.advanceTimersByTimeAsync(10_000)
    expect(shareFailureOf(await result)).toBe("unconfirmed")
    vi.useRealTimers()
  })

  it("reads one moment's audience afresh", async () => {
    const { provider, seen } = providerAnswering(() => ({ status: 200, body: `[${ROW}]` }))
    expect(await provider.readMomentSharing(MOMENT)).toEqual(momentSharing("connections"))
    expect(seen[0].url).toContain(`id=eq.${MOMENT}`)
    expect(seen[0].url).toContain("user_id=eq.alice")
  })
})

describe("who to share with", () => {
  afterEach(() => vi.restoreAllMocks())

  it("asks for a moment, and leaves the id out for one not saved yet", async () => {
    const { provider, seen } = providerAnswering(() => ({ status: 200, body: `["${LEA}"]` }))
    expect(await provider.sharingSuggestions(MOMENT)).toEqual([LEA])
    await provider.sharingSuggestions(null)
    expect(seen).toEqual([
      { url: expect.stringContaining("/rest/v1/rpc/sharing_suggestions"), body: { p_moment_id: MOMENT } },
      { url: expect.stringContaining("/rest/v1/rpc/sharing_suggestions"), body: {} },
    ])
  })

  it("throws when the call fails, for the caller to fall back", async () => {
    const { provider } = providerAnswering(() => ({ status: 500, body: `{"message":"boom"}` }))
    await expect(provider.sharingSuggestions(null)).rejects.toThrow("boom")
  })
})
