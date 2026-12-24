/** The closed list `report_content` accepts, in the order the apps show it. */
export const REPORT_REASONS = [
  "harassment",
  "hate",
  "impersonation",
  "sexual",
  "violence",
  "self_harm",
  "illegal",
  "spam",
  "other",
] as const

export type ReportReason = (typeof REPORT_REASONS)[number]

/** `content_reports.detail` refuses more. */
export const REPORT_DETAIL_MAX = 1000

/** What is reported. A public profile goes by its handle: the page knows no user id. */
export type ReportTarget =
  | { kind: "moment"; id: string }
  | { kind: "glyph"; id: string }
  | { kind: "profile"; handle: string }

export type ReportCall =
  | {
      fn: "report_content"
      args: { p_target_kind: "moment" | "glyph"; p_target_id: string; p_reason: ReportReason; p_detail?: string }
    }
  | { fn: "report_public_profile"; args: { p_handle: string; p_reason: ReportReason; p_detail?: string } }

/** The RPC a report is filed with. A blank detail is left out. */
export function reportCall(target: ReportTarget, reason: ReportReason, detail: string): ReportCall {
  const trimmed = detail.trim()
  const said = { p_reason: reason, ...(trimmed && { p_detail: trimmed }) }
  if (target.kind === "profile") return { fn: "report_public_profile", args: { p_handle: target.handle, ...said } }
  return { fn: "report_content", args: { p_target_kind: target.kind, p_target_id: target.id, ...said } }
}

export type ReportErrorKey = "unavailable" | "own" | "generic"

/** The copy for a refused report, from the slug the database raised. */
export function reportErrorKey(err: unknown): ReportErrorKey {
  const message = err instanceof Error ? err.message : ""
  if (message.includes("cannot_report_own")) return "own"
  if (message.includes("not_found")) return "unavailable"
  return "generic"
}
