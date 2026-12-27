import { momentErrorKey, type ShareFailure } from "@/lib/data/moment-write-error"
import { momentSharing } from "@/lib/data/moment-sharing"
import type { ShowOutcome } from "@/lib/sharing/show-to-one"
import { saveWords, type SaveWords } from "@/lib/sharing/save-words"
import type { Moment, MomentSharing } from "@/lib/types"
import { afterLostAnswer, shareAgain } from "./keep-flow"

/**
 * A moment kept whose second call, the share, failed (#1516, F12): what was
 * asked, and how it failed. The kept page says so and tries again.
 */
export type PendingShare = {
  sharing: MomentSharing
  failure: ShareFailure
  /** Whom it was asked for, for when the connections cannot be read again. */
  names?: readonly string[]
  /** The one person it was to add, whoever else sees the moment: only they are concerned. */
  adds?: { connectionId: string; name: string }
}

const held = new Map<string, PendingShare>()
const listeners = new Set<() => void>()
const changed = () => listeners.forEach((listener) => listener())

/** In memory only: a reload forgets it, and the moment then truthfully says Me. */
export const pendingShares = {
  set(momentId: string, pending: PendingShare): void {
    held.set(momentId, pending)
    changed()
  },
  get(momentId: string): PendingShare | undefined {
    return held.get(momentId)
  },
  clear(momentId: string): void {
    if (held.delete(momentId)) changed()
  },
  subscribe(listener: () => void): () => void {
    listeners.add(listener)
    return () => {
      listeners.delete(listener)
    }
  },
}

/**
 * What to say of a share that was never sent, with no page left to say it. The
 * moment is private for sure only when no earlier share may have landed.
 */
export function unsentFailure(momentId: string): ShareFailure {
  return pendingShares.get(momentId)?.failure ?? "refused"
}

/** The share to retry once these people are gone; null when nobody is left. */
export function shareWithout(sharing: MomentSharing, knownIds: readonly string[]): MomentSharing | null {
  if (sharing.level !== "people") return sharing
  const connectionIds = sharing.connectionIds.filter((id) => knownIds.includes(id))
  return connectionIds.length > 0 ? { ...sharing, connectionIds } : null
}

/** The line shows only while the moment is still at Me, or while the one person to add is left out. */
export function showsPending(pending: PendingShare | undefined, moment: Moment): pending is PendingShare {
  if (!pending) return false
  const { sharing } = moment
  if (sharing === null || sharing.level === "secret") return true
  return pending.adds !== undefined && sharing.level === "people" && !sharing.connectionIds.includes(pending.adds.connectionId)
}

/** What the line says: who cannot see it yet, or that we could not check. */
export type PendingWords =
  | Extract<SaveWords, { key: "one" | "two" | "many" }>
  | { key: "connections" | "public" | "unchecked" }
  | { key: "added"; values: { name: string } }

/** `known` is null while the connections are not known. */
export function pendingWords({ sharing, failure, names = [], adds }: PendingShare, known: readonly string[] | null): PendingWords {
  if (failure === "unconfirmed") return { key: "unchecked" }
  if (adds) return { key: "added", values: { name: adds.name } }
  const words = saveWords(sharing, known ?? names)
  if (words.key === "one" || words.key === "two" || words.key === "many") return words
  // Me is never pending: there was no second call to fail.
  return { key: words.key === "me" ? "unchecked" : words.key }
}

export type RetryOutcome =
  | { kind: "none" | "onlyMe" | "gone" }
  /** One more person who was not added: no longer a connection, or to be chosen in the sharing sheet. */
  | { kind: "notConnected" | "sheet" }
  | { kind: "shared"; fewer: boolean }
  | { kind: "failed"; failure: ShareFailure; personGone: boolean }

/**
 * One `set_moment_audience`. The store of pending shares is brought up to date
 * here, so it stays true when the page is left before the answer. `asked` is
 * what a failure offers to try again, `sharing` what is sent: null when nobody
 * is left.
 */
async function sendShare(
  momentId: string,
  asked: Omit<PendingShare, "failure">,
  sharing: MomentSharing | null,
  share: (sharing: MomentSharing) => Promise<void>,
): Promise<RetryOutcome> {
  const lostBefore = pendingShares.get(momentId)?.failure === "unconfirmed"
  const errorKeys: ReturnType<typeof momentErrorKey>[] = []
  const outcome = await shareAgain(sharing?.level ?? "secret", async () => {
    if (!sharing) return
    try {
      await share(sharing)
    } catch (err) {
      errorKeys.push(momentErrorKey(err))
      throw err
    }
  })
  const [key] = errorKeys
  if (outcome === "shared" || outcome === "onlyMe" || key === "momentNotFound") {
    pendingShares.clear(momentId)
    if (outcome === "onlyMe") return { kind: "onlyMe" }
    if (outcome !== "shared") return { kind: "gone" }
    return { kind: "shared", fewer: (sharing?.connectionIds.length ?? 0) < asked.sharing.connectionIds.length }
  }
  const failure = afterLostAnswer(lostBefore, outcome)
  pendingShares.set(momentId, { ...asked, failure })
  return { kind: "failed", failure, personGone: key === "personGone" }
}

/** One Retry. `knownIds` is null while the connections are not known. */
export async function retryPendingShare(
  momentId: string,
  steps: { knownIds: readonly string[] | null; share: (sharing: MomentSharing) => Promise<void> },
): Promise<RetryOutcome> {
  const pending = pendingShares.get(momentId)
  if (!pending) return { kind: "none" }
  const sharing = steps.knownIds ? shareWithout(pending.sharing, steps.knownIds) : pending.sharing
  return sendShare(momentId, { sharing: pending.sharing, names: pending.names }, sharing, steps.share)
}

/** The camera's Show: a moment already kept, shown for the first time. */
export function showMoment(
  momentId: string,
  sharing: MomentSharing,
  share: (sharing: MomentSharing) => Promise<void>,
  names?: readonly string[],
): Promise<RetryOutcome> {
  return sendShare(momentId, { sharing, names }, sharing, share)
}

/** Show to one more person, and its Retry: `show` reads who sees the moment now, then adds them or says why not. */
export async function showOneMore(
  momentId: string,
  adds: NonNullable<PendingShare["adds"]>,
  show: () => Promise<ShowOutcome>,
): Promise<RetryOutcome> {
  const sharing = momentSharing("people", [adds.connectionId])
  const answers: ShowOutcome[] = []
  const outcome = await sendShare(momentId, { sharing, names: [adds.name], adds }, sharing, async () => {
    answers.push(await show())
  })
  const [answer] = answers
  if (!answer || answer === "shared") return outcome
  return { kind: answer === "seen" ? "none" : answer }
}

/** They are shown what is on screen, never an older text: no save, no share. */
export async function shareAfterSaving(
  flush: () => Promise<boolean>,
  send: () => Promise<RetryOutcome>,
): Promise<RetryOutcome | { kind: "unsaved" }> {
  return (await flush()) ? send() : { kind: "unsaved" }
}
