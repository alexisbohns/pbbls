import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { momentErrorKey } from "./moment-write-error"
import { SupabaseProvider } from "./supabase-provider"

// A person linked to a connection, against a real supabase-js client whose
// fetch records the request and answers what PostgREST would.
type Seen = { url: string; method: string; body: unknown }
type Answer = { status: number; body: string }

const TOM = "a1a2085e-59bb-4920-9a97-6f5a08333ea0"
const LEA = "83a4489c-b437-4d2d-b7ea-20deabcc463b"
const PEER = "57d15e67-afef-43f7-b467-e823aa2e8084"
const row = (id: string, name: string, connection_id: string | null) => ({
  id, user_id: "alice", name, glyph_id: "g", connection_id, created_at: "2026-12-01T00:00:00Z", updated_at: "2026-12-01T00:00:00Z",
})
const DONE: Answer = { status: 204, body: "" }

function providerAnswering(rpc: Answer | (() => Promise<Answer>) = DONE, tomLink: string | null = null) {
  const seen: Seen[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = decodeURIComponent(String(input))
        const method = init?.method ?? "GET"
        seen.push({ url, method, body: typeof init?.body === "string" ? JSON.parse(init.body) : null })
        const answer = async (): Promise<Answer> => {
          if (url.includes("/rpc/")) return typeof rpc === "function" ? rpc() : rpc
          if (method === "POST") return { status: 201, body: JSON.stringify(row("new", "Inès", null)) }
          if (method === "PATCH") return { status: 200, body: JSON.stringify(row(TOM, "Tommy", PEER)) }
          return { status: 200, body: url.includes("/souls") ? JSON.stringify([row(TOM, "Tom", tomLink), row(LEA, "Léa", null)]) : "[]" }
        }
        const { status, body } = await answer()
        return new Response(status === 204 ? null : body, { status, headers: { "Content-Type": "application/json" } })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

const links = (provider: SupabaseProvider) =>
  Object.fromEntries(provider.getStore().souls.map((s) => [s.name, s.connection_id]))

describe("a person linked to a connection", () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it("is read with the link, and created and renamed without losing it", async () => {
    const { provider, seen } = providerAnswering(DONE, PEER)
    await provider.loadFromSupabase()
    expect(links(provider)).toEqual({ Tom: PEER, Léa: null })
    expect((await provider.createSoul({ name: "Inès" })).connection_id).toBeNull()
    expect((await provider.updateSoul(TOM, { name: "Tommy" })).connection_id).toBe(PEER)
    expect(links(provider)).toEqual({ Tommy: PEER, Léa: null, Inès: null })
    // The server refuses a direct write of the column.
    expect(JSON.stringify(seen.filter((s) => s.method !== "GET").map((s) => s.body))).not.toContain("connection_id")
  })

  it("links and unlinks with one call each, lowercased, and the store follows", async () => {
    const { provider, seen } = providerAnswering()
    await provider.loadFromSupabase()
    const before = seen.length
    await provider.linkSoul(TOM.toUpperCase(), PEER.toUpperCase())
    expect(links(provider)).toEqual({ Tom: PEER, Léa: null })
    await provider.linkSoul(TOM, null)
    expect(links(provider)).toEqual({ Tom: null, Léa: null })
    const url = expect.stringContaining("/rest/v1/rpc/link_soul")
    expect(seen.slice(before)).toEqual([
      { url, method: "POST", body: { p_soul_id: TOM, p_connection_id: PEER } },
      { url, method: "POST", body: { p_soul_id: TOM, p_connection_id: null } },
    ])
  })

  it.each([
    ["23505", "connection_already_linked", "connectionLinked"],
    ["P0002", "connection_not_found", "personGone"],
    ["42501", "soul_not_owned", "soulNotOwned"],
  ])("leaves the store alone on a refusal (%s %s)", async (code, message, key) => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const { provider } = providerAnswering({ status: 400, body: JSON.stringify({ code, message }) })
    await provider.loadFromSupabase()
    const err = await provider.linkSoul(TOM, PEER).catch((e: unknown) => e)
    expect(momentErrorKey(err)).toBe(key)
    expect(links(provider)).toEqual({ Tom: null, Léa: null })
  })

  it("stops waiting for an answer after 10 seconds", async () => {
    const { provider } = providerAnswering(() => new Promise<Answer>(() => {}))
    await provider.loadFromSupabase()
    vi.useFakeTimers()
    const result = provider.linkSoul(TOM, PEER).catch((e: unknown) => e)
    await vi.advanceTimersByTimeAsync(10_000)
    expect(momentErrorKey(await result)).toBe("generic")
  })

  it("loses the link with the connection, and keeps it when removing fails", async () => {
    const { provider } = providerAnswering(DONE, PEER)
    await provider.loadFromSupabase()
    await provider.removeConnection(PEER)
    expect(links(provider)).toEqual({ Tom: null, Léa: null })

    const failing = providerAnswering({ status: 500, body: `{"message":"down"}` }, PEER).provider
    await failing.loadFromSupabase()
    await expect(failing.removeConnection(PEER)).rejects.toThrow()
    expect(links(failing)).toEqual({ Tom: PEER, Léa: null })
  })
})
