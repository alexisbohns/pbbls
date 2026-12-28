import { removeVoicePayload, type SaveMomentPayload } from "@/lib/data/moment-payloads"
import { isRefusal, momentErrorKey } from "@/lib/data/moment-write-error"
import { withTimeout } from "@/lib/utils/with-timeout"

/** Past this, a read or a write that takes a voice back is not waited for. */
const UNDO_TIMEOUT_MS = 10_000

/** The moment a voice is on. `onlyVoice`: no name, words, photo, pebble or people. */
export type VoiceHolder = { momentId: string; onlyVoice: boolean }

export type LostSaveDeps = {
  /** Read afresh, null when no moment holds this voice. Throws when the read fails. */
  findVoiceHolder(voiceId: string): Promise<VoiceHolder | null>
  saveMoment(payload: SaveMomentPayload): Promise<string>
  deleteMoment(momentId: string): Promise<void>
  /** Best-effort; the bucket keeps a file that a voice note uses. */
  removeVoiceFile(voiceId: string): Promise<void>
}

/**
 * `gone`: no moment holds the voice. `left`: the voice is gone, and the moment
 * it was on stays. `unknown`: nobody can tell.
 */
export type Undone = "gone" | "left" | "unknown"

/**
 * The voices of one page whose save was sent and never answered: each may be on
 * the server. Saving again goes to the moment they made, and giving them up
 * takes them back.
 */
export function createLostSave() {
  let latest: LostSaveDeps | null = null
  const deps = (): LostSaveDeps => {
    if (!latest) throw new Error("no page to save from")
    return latest
  }
  let sent: string[] = []
  /** The moment a lost save made, once it was found. */
  let momentId: string | null = null
  let undoing: Promise<unknown> = Promise.resolve()

  const forget = () => {
    sent = []
    momentId = null
  }

  /** The moment made by a lost save that this save, with its own voice, would not lead to. */
  const madeEarlier = async (voiceId: string | undefined): Promise<string | null> => {
    for (const id of sent) {
      if (momentId) break
      if (id !== voiceId) momentId = (await deps().findVoiceHolder(id))?.momentId ?? null
    }
    return momentId
  }

  const takeBack = async (voiceId: string, canDelete: boolean): Promise<Undone> => {
    const limited = <T>(work: Promise<T>) => withTimeout(work, UNDO_TIMEOUT_MS, "taking a voice back")
    try {
      const holder = await limited(deps().findVoiceHolder(voiceId))
      if (!holder) return "gone"
      const empties = canDelete && holder.onlyVoice
      await limited<unknown>(
        empties ? deps().deleteMoment(holder.momentId) : deps().saveMoment(removeVoicePayload(holder.momentId)),
      )
      return empties ? "gone" : "left"
    } catch (err) {
      console.error("[voice] could not take a voice back", err)
      return "unknown"
    }
  }

  return {
    /** The page's latest functions. */
    use: (next: LostSaveDeps) => {
      latest = next
    },

    /** Whether an unanswered save carried this voice, or any at all. */
    has: (voiceId?: string): boolean => (voiceId ? sent.includes(voiceId) : sent.length > 0),

    /** Runs a save that carries `voiceId`, if any. `earlier` is the moment to save onto, when a lost save made one. */
    send: async <T>(voiceId: string | undefined, save: (earlier: string | null) => Promise<T>): Promise<T> => {
      // Never over a voice being taken back from the same moment.
      await undoing
      let saved: T
      try {
        saved = await save(await madeEarlier(voiceId))
      } catch (err) {
        if (isRefusal(err)) {
          if (momentErrorKey(err) === "momentNotFound") forget()
        } else if (voiceId && !sent.includes(voiceId)) sent.push(voiceId)
        throw err
      }
      const replaced = sent.filter((id) => id !== voiceId)
      forget()
      replaced.forEach((id) => void deps().removeVoiceFile(id))
      return saved
    },

    /**
     * Not wanted any more: whatever a lost save left goes, file and all.
     * `canDelete` is for a moment these saves made out of the voice alone: a
     * fresh read must still show nothing else on it.
     */
    undo: (canDelete: boolean): Promise<Undone> => {
      const voices = sent
      const known = momentId !== null
      forget()
      const work = (async (): Promise<Undone> => {
        const each: Undone[] = known ? ["left"] : []
        for (const id of voices) {
          each.push(await takeBack(id, canDelete))
          await deps().removeVoiceFile(id)
        }
        return each.find((one) => one === "unknown") ?? each.find((one) => one === "left") ?? "gone"
      })()
      undoing = work
      return work
    },
  }
}

export type LostSave = ReturnType<typeof createLostSave>
