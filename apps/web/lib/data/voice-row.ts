import type { VoiceNote } from "@/lib/types"

// ---------------------------------------------------------------------------
// Voice notes (#1727, #1730). `v_moments_full.voice` is
// `{ id, storage_path, duration_ms }` or null, and only the author's rows carry
// it. Tolerant like the rest of the row decoding: a malformed voice is no voice,
// never a moment that fails to load.
// ---------------------------------------------------------------------------

export function voiceFromRow(raw: unknown): VoiceNote | null {
  if (raw === null || raw === undefined) return null
  if (typeof raw === "object") {
    const v = raw as Record<string, unknown>
    if (
      typeof v.id === "string" &&
      v.id !== "" &&
      typeof v.storage_path === "string" &&
      v.storage_path !== "" &&
      typeof v.duration_ms === "number" &&
      v.duration_ms > 0
    ) {
      return { id: v.id, storage_path: v.storage_path, duration_ms: v.duration_ms }
    }
  }
  console.warn("[moments] unreadable voice note")
  return null
}

const isBlank = (raw: unknown) => raw === null || (typeof raw === "string" && raw.trim() === "")
const isEmptyList = (raw: unknown) => Array.isArray(raw) && raw.length === 0

/**
 * The voice is all the moment holds, so the moment can go with it. Read from the
 * row itself: whatever is unreadable or absent there counts as something held.
 */
export function rowHoldsOnlyVoice(row: Record<string, unknown>): boolean {
  return isBlank(row.name) && isBlank(row.description) && isEmptyList(row.snaps) && isEmptyList(row.souls) && row.pebble === null
}

/** The files `delete_moment` returns under `voice_storage_paths`, each a whole object path. */
export function deleteMomentVoicePaths(raw: unknown): string[] {
  if (typeof raw !== "object" || raw === null) return []
  const paths = (raw as Record<string, unknown>).voice_storage_paths
  if (!Array.isArray(paths)) return []
  return paths.filter((p): p is string => typeof p === "string" && p !== "")
}
