import { createClient } from "@supabase/supabase-js"
import { describe, expect, it } from "vitest"
import { REPORT_REASONS, reportCall, reportErrorKey, type ReportReason, type ReportTarget } from "./content-report"
import { SupabaseProvider } from "./supabase-provider"

const MOMENT = "daa2a992-16d1-459a-90d0-e3d42fb863a9"

/** A provider whose server answers `status`, and what it was sent. */
async function send(target: ReportTarget, reason: ReportReason, detail: string, message?: string) {
  const seen: { path: string; body: unknown }[] = []
  const client = createClient("http://localhost:54321", "anon-key", {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: async (input: RequestInfo | URL, init?: RequestInit) => {
        seen.push({ path: new URL(String(input)).pathname, body: JSON.parse(String(init?.body)) })
        return new Response(JSON.stringify(message ? { code: "P0001", message } : { id: "r", status: "open" }), {
          status: message ? 400 : 200,
          headers: { "Content-Type": "application/json" },
        })
      },
    },
  })
  const error = await new SupabaseProvider("alice", client).report(target, reason, detail).then(
    () => null,
    (err: unknown) => err,
  )
  return { seen, error }
}

describe("a report", () => {
  it("files a moment and a glyph by id", async () => {
    const { seen, error } = await send({ kind: "moment", id: MOMENT }, "harassment", "  It names me.  ")
    expect(error).toBeNull()
    expect(seen).toEqual([
      {
        path: "/rest/v1/rpc/report_content",
        body: { p_target_kind: "moment", p_target_id: MOMENT, p_reason: "harassment", p_detail: "It names me." },
      },
    ])
    expect(reportCall({ kind: "glyph", id: "g" }, "sexual", " ").args).toEqual({
      p_target_kind: "glyph",
      p_target_id: "g",
      p_reason: "sexual",
    })
  })

  it("files a public profile by its handle, never by a user id", async () => {
    const { seen } = await send({ kind: "profile", handle: "mia" }, "spam", "")
    expect(seen).toEqual([
      { path: "/rest/v1/rpc/report_public_profile", body: { p_handle: "mia", p_reason: "spam" } },
    ])
  })

  it("says why it was refused", async () => {
    const target: ReportTarget = { kind: "moment", id: MOMENT }
    expect(reportErrorKey((await send(target, "spam", "", "not_found")).error)).toBe("unavailable")
    expect(reportErrorKey((await send(target, "spam", "", "cannot_report_own")).error)).toBe("own")
    expect(reportErrorKey((await send(target, "spam", "", "boom")).error)).toBe("generic")
  })

  it("offers the nine reasons the database accepts", () => {
    expect([...REPORT_REASONS].sort()).toEqual(
      ["harassment", "hate", "illegal", "impersonation", "other", "self_harm", "sexual", "spam", "violence"],
    )
  })
})
