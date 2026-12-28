import { momentSharing } from "@/lib/data/moment-sharing"
import type { Connection, Moment, MomentAudience, MomentSharing, Soul } from "@/lib/types"

// ---------------------------------------------------------------------------
// A person of the journal who is also a connection (F15, F16), pure: which link
// to suggest, and whom to offer to show a moment to. Nothing here shares.
// ---------------------------------------------------------------------------

/** Trimmed, inner spaces collapsed, without accents or case. */
function nameKey(name: string): string {
  return name.normalize("NFD").replace(/\p{M}/gu, "").trim().replace(/\s+/g, " ").toLowerCase()
}

/**
 * The connection this name is, by its full name or its first word; null when
 * two could be, rather than the wrong one. A name of several words only ever
 * equals a full name.
 */
export function matchingConnection(
  name: string,
  connections: readonly Connection[],
  souls: readonly Soul[],
): Connection | null {
  const wanted = nameKey(name)
  if (!wanted) return null
  const candidates = connections.filter(({ peer }) => {
    const full = nameKey(peer.displayName)
    return full === wanted || full.split(" ")[0] === wanted
  })
  const [only] = candidates
  // Counted before the taken ones are left out: the other Léa is not a better guess.
  if (candidates.length !== 1 || souls.some((s) => s.connection_id === only.id)) return null
  return only
}

/** The connection this person is, among those known. */
export function linkedConnection(soul: Soul, connections: readonly Connection[]): Connection | null {
  return connections.find((c) => c.id === soul.connection_id) ?? null
}

/** `connections` is null while they are not known; one missing from the list is no link any more. */
export function isLinked(soul: Soul, connections: readonly Connection[] | null): boolean {
  return connections ? linkedConnection(soul, connections) !== null : soul.connection_id !== null
}

/** The other person this connection is already, or null. */
export function linkedElsewhere(connectionId: string, soulId: string, souls: readonly Soul[]): Soul | null {
  return souls.find((s) => s.connection_id === connectionId && s.id !== soulId) ?? null
}

export type LinkQuestion = { soul: Soul; connection: Connection }

/** Whom to ask about while noting: picked since the choice started, the latest first. */
export function linkQuestion({
  before,
  staged,
  souls,
  connections,
  isDeclined,
}: {
  before: readonly string[]
  staged: readonly string[]
  souls: readonly Soul[]
  /** Null while they are not known. */
  connections: readonly Connection[] | null
  isDeclined: (soulId: string, connectionId: string) => boolean
}): LinkQuestion | null {
  if (!connections) return null
  for (const id of [...staged].reverse()) {
    const soul = souls.find((s) => s.id === id)
    if (!soul || before.includes(id) || isLinked(soul, connections)) continue
    const connection = matchingConnection(soul.name, connections, souls)
    if (connection && !isDeclined(id, connection.id)) return { soul, connection }
  }
  return null
}

/**
 * Whether showing the moment to one more connection would show them something
 * they cannot see yet. A voice is never theirs to hear, and a photo kept
 * private at the last answer stays so.
 */
function canShowTo(moment: Moment, connectionId: string): boolean {
  const { sharing } = moment
  if (!sharing || sharing.level === "connections" || sharing.level === "public") return false
  if (sharing.connectionIds.includes(connectionId)) return false
  const hasText = Boolean(moment.name?.trim() || moment.description?.trim())
  const photoOpen = moment.snaps.length > 0 && (sharing.level === "secret" || sharing.photosShared)
  return hasText || photoOpen
}

export type ShowProposal = { soulId: string; connectionId: string }

/** "Show this moment to Tom too?": for the people just added, in the order of adding. */
export function showProposals(
  addedSoulIds: readonly string[],
  souls: readonly Soul[],
  connections: readonly Connection[],
  moment: Moment,
): ShowProposal[] {
  return addedSoulIds.flatMap((soulId) => {
    const soul = souls.find((s) => s.id === soulId)
    const connection = soul && moment.soul_ids.includes(soulId) ? linkedConnection(soul, connections) : null
    return connection && canShowTo(moment, connection.id) ? [{ soulId, connectionId: connection.id }] : []
  })
}

export type ShowAnswer =
  | { kind: "share"; sharing: MomentSharing }
  /** The photo must be asked about first. */
  | { kind: "sheet"; connectionId: string }
  /** Nothing to send: they can see it already, or are no longer a connection. */
  | { kind: "seen" | "notConnected" }

/** What Show does, from the moment as it is at the press. `connections` is null while they are not known. */
export function acceptShow(
  moment: Moment & { sharing: MomentSharing },
  connectionId: string,
  connections: readonly Connection[] | null,
): ShowAnswer {
  const { sharing } = moment
  const known = (id: string) => !connections || connections.some((c) => c.id === id)
  if (sharing.level === "public") return { kind: "seen" }
  if (!known(connectionId)) return { kind: "notConnected" }
  if (sharing.level === "connections" || sharing.connectionIds.includes(connectionId)) return { kind: "seen" }
  const mustAsk = sharing.level === "secret" && moment.snaps.length > 0
  // The photo made private meanwhile, with nothing else to see: theirs to decide too.
  if (mustAsk || !canShowTo(moment, connectionId)) return { kind: "sheet", connectionId }
  // Someone removed since: the server would refuse the whole choice.
  const others = sharing.connectionIds.filter(known)
  return { kind: "share", sharing: momentSharing("people", [...others, connectionId], sharing.photosShared) }
}

/** What the sharing sheet starts on with this person picked; null for what is saved. */
export function pickToStart(
  saved: MomentSharing,
  connectionId: string | undefined,
): { level: MomentAudience; connectionIds: string[] } | null {
  if (!connectionId || saved.level === "connections" || saved.level === "public") return null
  return { level: "people", connectionIds: [...new Set([...saved.connectionIds, connectionId])] }
}
