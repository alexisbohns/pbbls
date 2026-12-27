import type { Connection, MomentAudience } from "@/lib/types"

// ---------------------------------------------------------------------------
// The faces row (F7), pure: who is drawn, who is lit, and what a tap does.
// ---------------------------------------------------------------------------

export type Face =
  | { kind: "me" | "connections" | "public"; on: boolean }
  | { kind: "person"; id: string; on: boolean }
  | { kind: "stack"; ids: string[]; more: number }
  | { kind: "other" }

/** Suggested people drawn on the row, and picked ones before they stack. */
const ROW_PEOPLE = 2

/** A stack or a list of names past four shows three, then "+N". */
function upToFour<T>(items: readonly T[]): { shown: T[]; more: number } {
  const shown = items.length > 4 ? items.slice(0, 3) : [...items]
  return { shown, more: items.length - shown.length }
}

/**
 * One or two hexagons. A picked person is always drawn; a suggested one keeps
 * their place when picked, so the faces do not swap under a finger.
 */
function personFaces(picked: readonly string[], suggested: readonly string[]): Face[] {
  const top = suggested.slice(0, ROW_PEOPLE)
  const extras = picked.filter((id) => !top.includes(id))
  let room = ROW_PEOPLE - picked.length
  const kept = top.filter((id) => picked.includes(id) || room-- > 0)
  return [...extras, ...kept].map((id) => ({ kind: "person", id, on: picked.includes(id) }))
}

export function facesFor({
  level,
  pickedIds,
  connectionIds,
  suggestedIds,
}: {
  level: MomentAudience
  pickedIds: readonly string[]
  /** Null: not known yet, or failed. */
  connectionIds: readonly string[] | null
  suggestedIds: readonly string[]
}): Face[] {
  const known = (id: string) => connectionIds?.includes(id) ?? false
  const picked = level === "people" ? pickedIds.filter((id) => connectionIds === null || known(id)) : []
  const suggested = suggestedIds.filter(known)

  const { shown, more } = upToFour(picked)
  const people: Face[] =
    picked.length > ROW_PEOPLE
      ? [{ kind: "stack", ids: shown, more }]
      : [...personFaces(picked, suggested), { kind: "other" }]
  // With no connection there is nothing to offer, unless it is the level in force.
  const offersConnections = connectionIds === null || connectionIds.length > 0 || level === "connections"

  return [
    // `people` with nobody is read by nobody: Me.
    { kind: "me", on: level === "secret" || (level === "people" && picked.length === 0) },
    ...people,
    ...(offersConnections ? [{ kind: "connections", on: level === "connections" } as const] : []),
    { kind: "public", on: level === "public" },
  ]
}

/** A tap on a person's face. From any other level it picks them alone. */
export function afterPersonTap(
  level: MomentAudience,
  pickedIds: readonly string[],
  id: string,
): { level: MomentAudience; connectionIds: string[] } {
  const picked = level === "people" ? pickedIds : []
  const connectionIds = picked.includes(id) ? picked.filter((p) => p !== id) : [...picked, id]
  return { level: connectionIds.length === 0 ? "secret" : "people", connectionIds }
}

/** The names printed under a stack. */
export function stackLabel(names: readonly string[], more: number): string {
  return more > 0 ? `${names.join(", ")} +${more}` : names.join(", ")
}

/** Names in the ids' order. Someone whose name is not known yet is left out. */
export function faceNames(ids: readonly string[], connections: readonly Connection[], unnamed: string): string[] {
  return ids.flatMap((id) => {
    const connection = connections.find((c) => c.id === id)
    return connection ? [connection.peer.displayName.trim() || unnamed] : []
  })
}

/**
 * A newer answer to whom to suggest, for a row already on screen: those picked
 * keep their place in it, and the best guess takes the first one left.
 */
export function suggestAgain(
  shown: readonly string[],
  next: readonly string[],
  pickedIds: readonly string[],
): string[] {
  const drawn = personFaces(pickedIds, shown).flatMap((face) => (face.kind === "person" ? [face] : []))
  const held = new Map(drawn.flatMap((face, place) => (face.on ? [[face.id, place] as const] : [])))
  const order = next.filter((id) => !held.has(id))
  for (const [id, place] of held) order.splice(place, 0, id)
  return order
}

/**
 * The server's newer answer, to keep whole: it may come before the connections
 * are read, and `orderSuggestions` leaves out strangers when the row is drawn.
 */
export function serverAnswerAgain(
  shown: readonly string[] | null,
  serverIds: readonly string[],
  connections: readonly Connection[],
  pickedIds: readonly string[],
): string[] {
  // Nobody is drawn yet: no one to keep in place.
  if (connections.length === 0) return [...serverIds]
  const row = suggestAgain(orderSuggestions(shown, connections), orderSuggestions(serverIds, connections), pickedIds)
  return [...row, ...serverIds.filter((id) => !row.includes(id))]
}

/** The people in the folded pill over the keyboard (F11). */
export function foldedFaces(level: MomentAudience, pickedIds: readonly string[]): { ids: string[]; more: number } {
  const picked = level === "people" ? pickedIds : []
  const ids = picked.length > 3 ? picked.slice(0, ROW_PEOPLE) : [...picked]
  return { ids, more: picked.length - ids.length }
}

/** Who to suggest (F13): the server's order, or the newest connections when it could not say. */
export function orderSuggestions(serverIds: readonly string[] | null, connections: readonly Connection[]): string[] {
  const ids = connections.map((c) => c.id)
  return serverIds === null ? ids : serverIds.filter((id) => ids.includes(id))
}
