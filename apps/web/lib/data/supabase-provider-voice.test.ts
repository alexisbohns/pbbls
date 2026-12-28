import { createClient } from "@supabase/supabase-js"
import { afterEach, describe, expect, it, vi } from "vitest"
import { momentErrorKey } from "./moment-write-error"
import { SupabaseProvider } from "./supabase-provider"
import {
  IOS_ERR_MOMENT_EMPTY,
  WEB_DELETE_MOMENT_VOICE,
  WEB_DETAIL_VOICED,
} from "./__fixtures__/moments-captured"

// Voice notes, against a real supabase-js client whose fetch records the
// request and answers what PostgREST and Storage would: the seam is HTTP.
type Seen = { method: string; url: string; body: string | null }
type Answer = { status: number; body: string }

const MOMENT = "da733068-331e-4152-b382-551fe60f1328"
const PATH = "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"
const SAVED: Answer = { status: 200, body: JSON.stringify(MOMENT) }

const isRemove = (s: Seen) => s.method === "DELETE" && s.url.includes("/storage/v1/object/")

function providerAnswering(overrides: (url: string, method: string) => Answer | undefined = () => undefined) {
  const seen: Seen[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = decodeURIComponent(String(input))
        const method = init?.method ?? "GET"
        seen.push({ method, url, body: typeof init?.body === "string" ? init.body : null })
        const { status, body } = overrides(url, method) ?? {
          status: 200,
          body: url.includes("v_moments_full") ? WEB_DETAIL_VOICED : "[]",
        }
        return new Response(body, { status, headers: { "Content-Type": "application/json" } })
      },
    },
  })
  return { provider: new SupabaseProvider("alice", client), seen }
}

async function loaded(overrides?: (url: string, method: string) => Answer | undefined) {
  const made = providerAnswering(overrides)
  const store = await made.provider.loadFromSupabase()
  const moment = store.moments[0]
  const before = made.seen.length
  return { ...made, moment, after: () => made.seen.slice(before) }
}

afterEach(() => vi.restoreAllMocks())

describe("a voice note", () => {
  it("loads with its moment, without signing its file", async () => {
    const { moment, seen } = await loaded()
    expect(moment.voice).toEqual({ id: "02886352-41ed-44fd-85d9-4211eefaffa3", storage_path: PATH, duration_ms: 42000 })
    expect(seen.find((s) => s.url.includes("v_moments_full"))?.url).toMatch(/[=,]voice(,|&|$)/)
    expect(seen.filter((s) => s.url.includes("pebbles-voice"))).toEqual([])
  })

  it("is signed on demand from its own bucket", async () => {
    const { provider, seen } = providerAnswering(() => ({
      status: 200,
      body: `{"signedURL":"/object/sign/pebbles-voice/${PATH}?token=t"}`,
    }))
    const url = await provider.signVoice(PATH)
    expect(url).toBe(`http://localhost:54321/storage/v1/object/sign/pebbles-voice/${PATH}?token=t`)
    expect(seen).toEqual([
      {
        method: "POST",
        url: `http://localhost:54321/storage/v1/object/sign/pebbles-voice/${PATH}`,
        body: `{"expiresIn":3600}`,
      },
    ])
  })

  it("throws, and says so, when it cannot be signed", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider } = providerAnswering(() => ({
      status: 400,
      body: `{"statusCode":"404","error":"not_found","message":"Object not found"}`,
    }))
    await expect(provider.signVoice(PATH)).rejects.toThrow("Object not found")
    expect(warn).toHaveBeenCalledOnce()
  })

  /** The upload's one file, as the client puts it in the form. */
  const uploads = () => {
    const files: { url: string; type: string; size: number }[] = []
    const answering = (answer: Answer) => {
      const client = createClient("http://localhost:54321", "anon-key", {
        auth: { persistSession: false, autoRefreshToken: false },
        global: {
          fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
            const file = init?.body instanceof FormData ? init.body.get("") : null
            if (file instanceof Blob) files.push({ url: decodeURIComponent(String(input)), type: file.type, size: file.size })
            return new Response(answer.body, { status: answer.status, headers: { "Content-Type": "application/json" } })
          },
        },
      })
      return new SupabaseProvider("Alice", client)
    }
    return { files, answering }
  }
  const VOICE_ID = "02886352-41ed-44fd-85d9-4211eefaffa3"
  const recorded = new Blob(["sound"], { type: "audio/mp4;codecs=mp4a.40.2" })

  it("uploads as audio/mp4 to {user}/{voice}/voice.m4a, lowercased", async () => {
    const { files, answering } = uploads()
    const provider = answering({ status: 200, body: '{"Key":"pebbles-voice/x"}' })
    const path = `alice/${VOICE_ID}/voice.m4a`
    await expect(provider.uploadVoice(recorded, VOICE_ID.toUpperCase())).resolves.toEqual({ id: VOICE_ID, storage_path: path })
    expect(files).toEqual([
      { url: `http://localhost:54321/storage/v1/object/pebbles-voice/${path}`, type: "audio/mp4", size: 5 },
    ])
  })

  it("counts a voice file that already exists as uploaded", async () => {
    // Storage answers HTTP 400 and puts the real status in the body.
    const { answering } = uploads()
    const exists = { status: 400, body: '{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}' }
    await expect(answering(exists).uploadVoice(recorded, VOICE_ID)).resolves.toMatchObject({ id: VOICE_ID })
    const refused = { status: 400, body: '{"statusCode":"415","error":"invalid_mime_type","message":"mime type not supported"}' }
    await expect(answering(refused).uploadVoice(recorded, VOICE_ID)).rejects.toThrow("mime type not supported")
  })

  it("leads to the moment that holds it", async () => {
    const { provider, seen } = providerAnswering(() => ({ status: 200, body: `[{"moment_id":"${MOMENT}"}]` }))
    await expect(provider.findMomentByVoice(VOICE_ID.toUpperCase())).resolves.toBe(MOMENT)
    expect(seen[0].url).toContain(`/rest/v1/voice_notes?select=moment_id&id=eq.${VOICE_ID}`)
    const none = providerAnswering(() => ({ status: 200, body: "[]" }))
    await expect(none.provider.findMomentByVoice(VOICE_ID)).resolves.toBeNull()
    const down = providerAnswering(() => ({ status: 500, body: '{"message":"down"}' }))
    await expect(down.provider.findMomentByVoice(VOICE_ID)).rejects.toThrow("down")
  })

  it("is removed row first, then file", async () => {
    const { provider, moment, after } = await loaded((url) => (url.includes("/rpc/") ? SAVED : undefined))
    await provider.removeVoice(moment)
    const calls = after()
    expect(calls[0].url).toContain("/rest/v1/rpc/save_moment")
    expect(calls[0].body).toBe(`{"payload":{"id":"${MOMENT}","remove_voice":true}}`)
    const removes = calls.filter(isRemove)
    expect(removes).toEqual([
      {
        method: "DELETE",
        url: "http://localhost:54321/storage/v1/object/pebbles-voice",
        body: JSON.stringify({ prefixes: [PATH] }),
      },
    ])
    expect(calls.indexOf(removes[0])).toBe(calls.length - 1)
  })

  it("keeps its file when the save is refused, and the refusal reaches the caller", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {})
    const { provider, moment, after } = await loaded((url) =>
      url.includes("/rpc/") ? { status: 400, body: IOS_ERR_MOMENT_EMPTY } : undefined,
    )
    const err = await provider.removeVoice(moment).catch((e: unknown) => e)
    expect(momentErrorKey(err)).toBe("momentEmpty")
    expect(after().filter(isRemove)).toEqual([])
  })

  it("counts as removed when only the file cleanup fails", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {})
    const { provider, moment } = await loaded((url, method) => {
      if (url.includes("/rpc/")) return SAVED
      if (method === "DELETE") return { status: 500, body: `{"message":"boom"}` }
      return undefined
    })
    await expect(provider.removeVoice(moment)).resolves.toBeUndefined()
    expect(warn).toHaveBeenCalledOnce()
  })

  it("loses its file when its moment is deleted", async () => {
    const { provider, after } = await loaded((url) =>
      url.includes("/rpc/") ? { status: 200, body: WEB_DELETE_MOMENT_VOICE } : undefined,
    )
    await provider.deleteMoment(MOMENT)
    expect(after().filter(isRemove)).toEqual([
      {
        method: "DELETE",
        url: "http://localhost:54321/storage/v1/object/pebbles-voice",
        body: JSON.stringify({ prefixes: [PATH] }),
      },
    ])
  })
})
