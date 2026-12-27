import type { DraftStorage } from "@/lib/record/complete-draft-store"

// The "No" to "Is Inès also your connection?", one per person and
// connection, on this device (F16). Ids only, never names. Pure over an
// injected storage; `useLinkDeclines` binds it to `localStorage` and guards
// every access.

export const LINK_DECLINES_PREFIX = "pbbls-link-declines:"

const keyFor = (ownerId: string) => LINK_DECLINES_PREFIX + ownerId.toLowerCase()

/** One pair, as it is stored. */
export const declinePair = (soulId: string, connectionId: string) => `${soulId}:${connectionId}`.toLowerCase()

function read(store: DraftStorage, ownerId: string): string[] {
  const raw = store.getItem(keyFor(ownerId))
  if (raw === null) return []
  try {
    const parsed: unknown = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((pair): pair is string => typeof pair === "string") : []
  } catch (err) {
    console.warn("[link-declines] unreadable entry", err)
    return []
  }
}

export function isDeclined(store: DraftStorage, ownerId: string, soulId: string, connectionId: string): boolean {
  return read(store, ownerId).includes(declinePair(soulId, connectionId))
}

export function decline(store: DraftStorage, ownerId: string, soulId: string, connectionId: string): void {
  const pairs = new Set([...read(store, ownerId), declinePair(soulId, connectionId)])
  store.setItem(keyFor(ownerId), JSON.stringify([...pairs]))
}

/** Every account's, on sign-out and account deletion. Other keys survive. */
export function clearAllLinkDeclines(store: DraftStorage): void {
  const keys: string[] = []
  for (let i = 0; i < store.length; i++) {
    const key = store.key(i)
    if (key?.startsWith(LINK_DECLINES_PREFIX)) keys.push(key)
  }
  for (const key of keys) store.removeItem(key)
}
