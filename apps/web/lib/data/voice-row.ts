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

/** The files `delete_moment` returns under `voice_storage_paths`, each a whole object path. */
export function deleteMomentVoicePaths(raw: unknown): string[] {
  if (typeof raw !== "object" || raw === null) return []
  const paths = (raw as Record<string, unknown>).voice_storage_paths
  if (!Array.isArray(paths)) return []
  return paths.filter((p): p is string => typeof p === "string" && p !== "")
}
