import type { MomentSharing } from "@/lib/types"

/** What the keep button says (F8): a key under `sharing.keep` or `sharing.show`, with its values. */
export type SaveWords =
  | { key: "me" | "connections" | "public" }
  | { key: "one"; values: { name: string } }
  | { key: "two"; values: { first: string; second: string } }
  | { key: "many"; values: { count: number } }

/** `names` may hold fewer than the people picked, while they are unknown: they are then counted. */
export function saveWords(sharing: MomentSharing, names: readonly string[]): SaveWords {
  if (sharing.level === "secret") return { key: "me" }
  if (sharing.level !== "people") return { key: sharing.level }
  const count = sharing.connectionIds.length
  const [first, second] = names
  if (count === 1 && names.length === 1) return { key: "one", values: { name: first } }
  if (count === 2 && names.length === 2) return { key: "two", values: { first, second } }
  return { key: "many", values: { count } }
}

export type SaveVerb = "keep" | "show"

/**
 * Which of the two sets of words the button reads. A moment already kept and
 * left at Me has nothing to show; taken back to Me, it is kept for you.
 */
export function buttonWords(verb: SaveVerb, key: SaveWords["key"], changed: boolean): { verb: SaveVerb; idle: boolean } {
  if (verb === "keep" || key !== "me") return { verb, idle: false }
  return changed ? { verb: "keep", idle: false } : { verb, idle: true }
}
