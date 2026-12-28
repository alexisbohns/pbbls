import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { SupabaseProvider } from "./supabase-provider"

const MOMENT = "847f4ab7-ce89-4cce-b643-195f864743c4"

/** Answers `save_moment`; every read of the store fails. */
function setUp() {
  const seen: string[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL) => {
        const path = new URL(String(input)).pathname
        seen.push(path)
        const saved = path.endsWith("/rpc/save_moment")
        return new Response(saved ? `"${MOMENT}"` : '{"message":"down"}', {
          status: saved ? 200 : 400,
          headers: { "Content-Type": "application/json" },
        })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

describe("saving a moment and reading the store again", () => {
  afterEach(() => vi.restoreAllMocks())

  it("reads it after each save, unless told not to", async () => {
    vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider, seen } = setUp()
    await expect(provider.saveMoment({ name: "Swim" }, { reload: false })).resolves.toBe(MOMENT)
    expect(seen).toEqual(["/rest/v1/rpc/save_moment"])
    await expect(provider.saveMoment({ name: "Swim" })).resolves.toBe(MOMENT)
    expect(seen.length).toBeGreaterThan(2)
  })

  it("reads it on demand, and a failure is not an error", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider, seen } = setUp()
    await expect(provider.reload()).resolves.toBeUndefined()
    expect(seen.length).toBeGreaterThan(0)
    expect(warn).toHaveBeenCalled()
  })
})
