import type { Moment } from "@/lib/types"

/**
 * The kept page (#1516, F4), pure: which doors it offers and where it, and the
 * sentence opened from it, lead.
 */

export type KeptDoor = "people" | "pebble"

/** A door whose answer exists already is not shown. */
export function keptDoors(moment: Moment): KeptDoor[] {
  const doors: KeptDoor[] = []
  if (moment.soul_ids.length === 0) doors.push("people")
  if (moment.pebble === null) doors.push("pebble")
  return doors
}

/** A moment absent from a loaded store is gone: deleted, or never read back. */
export function keptView(loading: boolean, moment: Moment | undefined): "loading" | "gone" | "kept" {
  if (moment) return "kept"
  return loading ? "loading" : "gone"
}

/** How the sentence was reached: from the kept page, or from the camera's. */
export type KeptFrom = "kept" | "camera"

type FromParam = string | string[] | undefined

/** The kept page's own `?from=`: only the camera changes it. */
export function keptFrom(raw: FromParam): "camera" | null {
  return raw === "camera" ? "camera" : null
}

export function completeFrom(raw: FromParam): KeptFrom | null {
  return raw === "kept" || raw === "camera" ? raw : null
}

export function keptHref(id: string, from: KeptFrom | null): string {
  return from === "camera" ? `/record/kept/${id}?from=camera` : `/record/kept/${id}`
}

export function completeHref(id: string, from: "camera" | null): string {
  return `/record/complete/${id}?from=${from ?? "kept"}`
}

/** Done closes to where the flow started. */
export function doneHref(id: string, from: "camera" | null): string {
  return from === "camera" ? "/home" : `/path?focus=${id}`
}

/** ✕ on the sentence: back to the kept page it came from, else to the moment's page. */
export function closeSentence(id: string, from: KeptFrom | null): { href: string; replace: boolean } {
  return from ? { href: keptHref(id, from), replace: true } : { href: `/pebble/${id}`, replace: false }
}
