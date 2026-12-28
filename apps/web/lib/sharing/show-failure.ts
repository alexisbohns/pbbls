import { momentErrorKey, shareFailureOf, type MomentErrorKey } from "@/lib/data/moment-write-error"

/** What a refused or lost Show says: a key under `sharing`, or one under `moment.errors`. */
export type ShowFailure = { sharing: "error" | "keptUnchecked" } | { error: Exclude<MomentErrorKey, "generic"> }

/** `lostBefore`: an earlier answer was lost, so "nothing changed" would be a guess. */
export function showFailureOf(err: unknown, lostBefore: boolean): ShowFailure {
  if (lostBefore || shareFailureOf(err) === "unconfirmed") return { sharing: "keptUnchecked" }
  const key = momentErrorKey(err)
  return key === "generic" ? { sharing: "error" } : { error: key }
}
