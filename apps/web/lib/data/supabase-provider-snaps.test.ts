import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { SupabaseProvider } from "./supabase-provider"

// The canvas pipeline needs a DOM; what is under test is the upload's answers.
vi.mock("@/lib/utils/process-pebble-image", () => ({
  processPebbleImage: async () => ({ original: new Blob(["o"]), thumb: new Blob(["t"]) }),
}))

const SNAP_ID = "5b0c1c2e-9a1e-4a43-9a53-2f0f6f7d9e11"
const MOMENT = "847f4ab7-ce89-4cce-b643-195f864743c4"
const OK = { status: 200, body: '{"Key":"pebbles-media/x"}' }
// Storage answers HTTP 400 and puts the real status in the body.
const EXISTS = { status: 400, body: '{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}' }
const REFUSED = { status: 400, body: '{"statusCode":"403","error":"Unauthorized","message":"new row violates policy"}' }
const file = new File(["x"], "photo.jpg", { type: "image/jpeg" })

function providerAnswering(answer: (url: string) => { status: number; body: string }) {
  const seen: string[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL) => {
        const url = decodeURIComponent(String(input))
        seen.push(url)
        const { status, body } = answer(url)
        return new Response(body, { status, headers: { "Content-Type": "application/json" } })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

describe("uploading a snap again", () => {
  afterEach(() => vi.restoreAllMocks())

  it("writes under the id it is given", async () => {
    const { provider, seen } = providerAnswering(() => OK)
    await expect(provider.uploadSnap(file, SNAP_ID.toUpperCase())).resolves.toEqual({
      id: SNAP_ID,
      storage_path: `alice/${SNAP_ID}`,
      sort_order: 0,
    })
    expect(seen.map((url) => url.split("/pebbles-media/")[1]).sort()).toEqual([
      `alice/${SNAP_ID}/original.jpg`,
      `alice/${SNAP_ID}/thumb.jpg`,
    ])
  })

  it.each(["original.jpg", "thumb.jpg"])("counts a %s that already exists as uploaded", async (name) => {
    const { provider } = providerAnswering((url) => (url.endsWith(name) ? EXISTS : OK))
    await expect(provider.uploadSnap(file, SNAP_ID)).resolves.toMatchObject({ id: SNAP_ID })
  })

  it("still fails on any other upload error", async () => {
    const { provider } = providerAnswering((url) => (url.endsWith("thumb.jpg") ? REFUSED : EXISTS))
    await expect(provider.uploadSnap(file, SNAP_ID)).rejects.toThrow("Snap thumb upload failed")
  })
})

describe("findMomentBySnap", () => {
  afterEach(() => vi.restoreAllMocks())

  it("reads the snap's moment", async () => {
    const { provider, seen } = providerAnswering(() => ({ status: 200, body: `[{"moment_id":"${MOMENT}"}]` }))
    await expect(provider.findMomentBySnap(SNAP_ID)).resolves.toBe(MOMENT)
    expect(seen[0]).toContain(`/rest/v1/snaps?select=moment_id&id=eq.${SNAP_ID}`)
  })

  it("answers null for a snap no moment uses", async () => {
    const { provider } = providerAnswering(() => ({ status: 200, body: "[]" }))
    await expect(provider.findMomentBySnap(SNAP_ID)).resolves.toBeNull()
  })

  it("throws when the read fails", async () => {
    const { provider } = providerAnswering(() => ({ status: 500, body: '{"message":"down"}' }))
    await expect(provider.findMomentBySnap(SNAP_ID)).rejects.toThrow("down")
  })
})
