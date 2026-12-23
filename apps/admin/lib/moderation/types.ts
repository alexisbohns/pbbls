// apps/admin/lib/moderation/types.ts

/**
 * Target kinds a report can point at — mirrors the SQL CHECK on content_reports.
 * Since the moments/pebbles split (#1046) a report targets the moment, what
 * happened, not one person's pebble on it.
 */
export type ReportTargetKind = "moment" | "profile" | "glyph"

export type ReportStatus = "open" | "actioned" | "dismissed"

/** The nine reason slugs. Clients localise them; the admin shows English copy. */
export type ReportReason =
  | "sexual"
  | "violence"
  | "hate"
  | "harassment"
  | "self_harm"
  | "illegal"
  | "spam"
  | "impersonation"
  | "other"

export const REASON_LABELS: Record<ReportReason, string> = {
  sexual: "Sexual content",
  violence: "Violence",
  hate: "Hate speech",
  harassment: "Harassment",
  self_harm: "Self-harm",
  illegal: "Illegal",
  spam: "Spam",
  impersonation: "Impersonation",
  other: "Other",
}

/** Who a moment is shared with now, mirroring the SQL CHECK on moments. */
export type MomentAudience = "secret" | "people" | "connections" | "public"

export const AUDIENCE_LABELS: Record<MomentAudience, string> = {
  secret: "not shared any more",
  people: "shared with named people",
  connections: "shared with connections",
  public: "public link",
}

/** `storage_path` is the photo's folder in pebbles-media, without the file name. */
export type ReportPhoto = { id: string; storage_path: string }

/**
 * The reported content as it read AT FILE TIME, captured server-side by
 * report_content. Shape varies by target_kind; every field is optional so a
 * future kind cannot break the render.
 */
export type TargetSnapshot = {
  name?: string | null
  description?: string | null
  handle?: string | null
  display_name?: string | null
  /** Present only when the moment was sharing its photos. */
  photos?: ReportPhoto[] | null
}

/**
 * Live content beside the snapshot. The two disagreeing is the evidence.
 * A moment carries `hidden` (moderation flag) and `audience`.
 */
export type TargetLive = TargetSnapshot & {
  audience?: MomentAudience | null
  hidden?: boolean | null
  public_profile?: boolean | null
  listed?: boolean | null
}

/**
 * A row from admin_list_content_reports.
 *
 * Note there is deliberately NO reporter email, the same rule
 * admin_list_glyph_submissions follows since #766. A moderator judges the
 * content, not the person who flagged it.
 */
export type ContentReport = {
  id: string
  reporter_id: string | null
  target_kind: ReportTargetKind
  target_id: string
  target_user_id: string
  reason: ReportReason
  detail: string | null
  target_snapshot: TargetSnapshot | null
  target_live: TargetLive | null
  /** The owner deleted the reported content themselves — self-remediation. */
  target_missing: boolean
  /** Separates one bad moment from a bad account. */
  open_reports_against_target: number
  status: ReportStatus
  resolution_note: string | null
  resolved_at: string | null
  resolved_by: string | null
  created_at: string
}
