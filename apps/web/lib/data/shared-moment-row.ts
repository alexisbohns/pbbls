import type { ConnectionMoment, LinkedMoment, SharedMoment, SharedPhoto } from "@/lib/types"

function isRecord(raw: unknown): raw is Record<string, unknown> {
  return typeof raw === "object" && raw !== null && !Array.isArray(raw)
}

/** A blank text reads as absent, as the database's own "nothing to show" test does. */
function textOrNull(raw: unknown): string | null {
  return typeof raw === "string" && raw.trim() !== "" ? raw : null
}

/**
 * The four fields every shared moment carries, from `get_shared_moment` (the
 * public link) or one item of `list_shared_moments`. Null when it is not one:
 * the link RPC answers null for unknown, non-public and hidden ids alike.
 */
export function sharedMomentFromRpc(raw: unknown): SharedMoment | null {
  if (!isRecord(raw)) return null
  if (typeof raw.id !== "string" || typeof raw.happened_at !== "string") return null
  return {
    id: raw.id,
    name: textOrNull(raw.name),
    description: textOrNull(raw.description),
    happened_at: raw.happened_at,
  }
}

/** `get_shared_moment`. The file of each photo is served by `sharedPhotoUrl`. */
export function linkedMomentFromRpc(raw: unknown): LinkedMoment | null {
  const moment = sharedMomentFromRpc(raw)
  if (!moment || !isRecord(raw)) return null
  const photos: unknown[] = Array.isArray(raw.photos) ? raw.photos : []
  return {
    ...moment,
    photoIds: photos.flatMap((photo) => (isRecord(photo) && typeof photo.id === "string" ? [photo.id] : [])),
  }
}

/** A shared photo before it is signed: `thumbPath` is the file to sign. */
type SharedPhotoRow = Omit<SharedPhoto, "url"> & { thumbPath: string }

/** One item of `list_shared_moments`, before its photos are signed. */
export type ConnectionMomentRow = Omit<ConnectionMoment, "photos"> & { photos: SharedPhotoRow[] }

function photoFromRpc(raw: unknown): SharedPhotoRow[] {
  if (!isRecord(raw) || typeof raw.id !== "string" || typeof raw.storage_path !== "string") return []
  return [
    {
      id: raw.id,
      authorName: isRecord(raw.author) ? textOrNull(raw.author.display_name) : null,
      thumbPath: `${raw.storage_path}/thumb.jpg`,
    },
  ]
}

export function connectionMomentFromRpc(raw: unknown): ConnectionMomentRow | null {
  const moment = sharedMomentFromRpc(raw)
  if (!moment || !isRecord(raw)) return null
  const photos: unknown[] = Array.isArray(raw.photos) ? raw.photos : []
  return {
    ...moment,
    sharedWithYou: raw.shared_as === "you",
    photos: photos.flatMap(photoFromRpc),
  }
}
