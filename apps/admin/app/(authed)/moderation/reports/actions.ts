"use server"

import { revalidatePath } from "next/cache"
import { createServerSupabaseClient } from "@/lib/supabase/server"
import type { ReportTargetKind } from "@/lib/moderation/types"

export type ActionResult = { error: string } | undefined

const PHOTO_BUCKET = "pebbles-media"
/** Someone else's photo is signed for five minutes, on every surface (#1849). */
const PHOTO_TTL_SECONDS = 300

const QUEUE_PATH = "/moderation/reports"

/** Map the SQL error contract to English admin copy. */
function messageFor(code: string): string {
  switch (code) {
    case "not_admin":
      return "You are not authorized to perform this action."
    case "not_found":
      return "That report no longer exists."
    case "invalid_state":
      return "That report has already been resolved."
    case "invalid_outcome":
      return "A report can only be actioned or dismissed."
    case "invalid_kind":
      return "Glyphs are taken down by delisting, not by hiding."
    default:
      return "Something went wrong. Check the server console for details."
  }
}

/**
 * Close a report. `actioned` also performs the takedown, in the same
 * transaction as the verdict — so "the status says actioned" and "the content
 * is down" cannot drift apart. Since #833 the takedown is reversible: a moment
 * or profile is hidden rather than having its own settings overwritten.
 */
export async function resolveReport(
  reportId: string,
  outcome: "actioned" | "dismissed",
  note?: string,
): Promise<ActionResult> {
  const supabase = await createServerSupabaseClient()
  const { error } = await supabase.rpc("resolve_content_report", {
    p_report_id: reportId,
    p_outcome: outcome,
    p_note: note?.trim() ? note.trim() : undefined,
  })
  if (error) {
    console.error("[moderation] resolveReport failed:", error.message)
    return { error: messageFor(error.message) }
  }
  revalidatePath(QUEUE_PATH)
  return undefined
}

/**
 * Hide or un-hide content directly, independent of any report — the appeal
 * path. Un-hiding is how a wrongly-removed moment or profile comes back.
 */
export async function setContentHidden(
  targetKind: ReportTargetKind,
  targetId: string,
  hidden: boolean,
  note?: string,
): Promise<ActionResult> {
  const supabase = await createServerSupabaseClient()
  const { error } = await supabase.rpc("admin_set_content_hidden", {
    p_target_kind: targetKind,
    p_target_id: targetId,
    p_hidden: hidden,
    p_note: note?.trim() ? note.trim() : undefined,
  })
  if (error) {
    console.error("[moderation] setContentHidden failed:", error.message)
    return { error: messageFor(error.message) }
  }
  revalidatePath(QUEUE_PATH)
  return undefined
}

/**
 * Sign the photos of a reported moment, in the order given. The storage policy
 * opens only photos a report names, and only to an admin. A null is a file that
 * is gone: the owner removed the photo since.
 */
export async function signReportPhotos(
  storagePaths: string[],
): Promise<{ urls: (string | null)[] } | { error: string }> {
  const supabase = await createServerSupabaseClient()
  const { data, error } = await supabase.storage
    .from(PHOTO_BUCKET)
    .createSignedUrls(
      storagePaths.map((path) => `${path}/original.jpg`),
      PHOTO_TTL_SECONDS,
    )
  if (error) {
    console.error("[moderation] signReportPhotos failed:", error.message)
    return { error: "The photos could not be opened. Try again." }
  }
  return { urls: data.map((item) => item.signedUrl || null) }
}

/**
 * Free an impersonating handle back to the pool. DESTRUCTIVE and separate from
 * the default takedown on purpose: once released, anyone can claim the name.
 * The right tool for impersonation, the wrong one for everything else.
 */
export async function releaseHandle(userId: string, note?: string): Promise<ActionResult> {
  const supabase = await createServerSupabaseClient()
  const { error } = await supabase.rpc("admin_release_handle", {
    p_user_id: userId,
    p_note: note?.trim() ? note.trim() : undefined,
  })
  if (error) {
    console.error("[moderation] releaseHandle failed:", error.message)
    return { error: messageFor(error.message) }
  }
  revalidatePath(QUEUE_PATH)
  return undefined
}
