// ---------------------------------------------------------------------------
// The slugs `save_moment` / `complete_pebble` / `set_moment_souls` /
// `set_moment_audience` / `link_soul` raise, mapped to the i18n keys under `moment.errors` (R10). They
// arrive in the PostgREST error `message`; matching is `includes`, as on iOS.
// A `P0002` (no_data_found) with no known slug is a moment that is gone
// (Android's rule). `invalid_payload`, `invalid_snap` and anything unknown are
// client bugs or outages: the generic "Couldn't save". Delete failures never
// use this table (R15 has its own copy).
// ---------------------------------------------------------------------------

export const MOMENT_WRITE_SLUGS = {
  moment_empty: "momentEmpty",
  media_quota_exceeded: "mediaQuotaExceeded",
  pebble_needs_emotion: "pebbleNeedsEmotion",
  pebble_needs_valence: "pebbleNeedsValence",
  pebble_needs_domain: "pebbleNeedsDomain",
  soul_not_owned: "soulNotOwned",
  collection_not_owned: "collectionNotOwned",
  moment_not_found: "momentNotFound",
  connection_not_found: "personGone",
  connection_already_linked: "connectionLinked",
  not_authenticated: "notAuthenticated",
} as const

export type MomentErrorKey = (typeof MOMENT_WRITE_SLUGS)[keyof typeof MOMENT_WRITE_SLUGS] | "generic"

function keyFor(message: string, code: string | null): MomentErrorKey {
  for (const [slug, key] of Object.entries(MOMENT_WRITE_SLUGS)) {
    if (message.includes(slug)) return key
  }
  return code === "P0002" ? "momentNotFound" : "generic"
}

/** A refused moment write, carrying the copy key the screen shows. */
export class MomentWriteError extends Error {
  readonly key: MomentErrorKey
  readonly code: string | null

  constructor(
    fn: "save_moment" | "complete_pebble" | "set_moment_souls" | "set_moment_audience" | "link_soul",
    error: { message?: string; code?: string } | null,
  ) {
    const message = error?.message ?? "unknown"
    super(`${fn} failed: ${message}`)
    this.name = "MomentWriteError"
    this.code = error?.code ?? null
    this.key = keyFor(message, this.code)
  }
}

/**
 * The answer to `set_moment_audience` was lost and reading back did not show the
 * wanted sharing: it may have gone through, or still do so.
 */
export class SharingUnconfirmedError extends MomentWriteError {
  constructor() {
    super("set_moment_audience", { message: "answer lost, sharing unconfirmed" })
    this.name = "SharingUnconfirmedError"
  }
}

/** A server code means the server answered no. Without one the answer was lost, and the write may have gone through. */
export function isRefusal(err: unknown): boolean {
  return err instanceof MomentWriteError && Boolean(err.code)
}

/** `failed` means nothing was sent. */
export type ShareFailure = "refused" | "failed" | "unconfirmed"

export function shareFailureOf(err: unknown): ShareFailure {
  if (err instanceof SharingUnconfirmedError) return "unconfirmed"
  return isRefusal(err) ? "refused" : "failed"
}

/** The i18n key under `moment.errors` for any thrown value; anything but a MomentWriteError is "generic". */
export function momentErrorKey(err: unknown): MomentErrorKey {
  return err instanceof MomentWriteError ? err.key : "generic"
}
