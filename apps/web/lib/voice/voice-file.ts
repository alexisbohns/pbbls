import type { VoiceNote } from "@/lib/types"
import { withTimeout } from "@/lib/utils/with-timeout"

/** Past this, an upload has failed and can be tried again. */
const VOICE_UPLOAD_TIMEOUT_MS = 60_000

export type VoiceFileDeps = {
  /** A file that is already there counts as uploaded. */
  uploadVoice(blob: Blob, voiceId: string): Promise<{ id: string; storage_path: string }>
  /** Best-effort: never throws. The bucket keeps a file that a voice note uses. */
  removeVoiceFile(voiceId: string): Promise<void>
}

export type RecordedVoice = { blob: Blob; durationMs: number; voiceId: string; startedAt: string }

/**
 * One recording on its way to the store: the same id and the same bytes at every
 * try, whatever the network does (spec F5).
 */
export function createVoiceFile(voice: RecordedVoice, deps: () => VoiceFileDeps) {
  let note: VoiceNote | null = null
  let landing: Promise<VoiceNote> | null = null
  /** Its file may be there from the first try on, whatever the answer. */
  let tried = false
  let letGo = false

  const remove = () => void deps().removeVoiceFile(voice.voiceId)

  const send = async (): Promise<VoiceNote> => {
    tried = true
    try {
      const { id, storage_path } = await deps().uploadVoice(voice.blob, voice.voiceId)
      note = { id, storage_path, duration_ms: voice.durationMs }
      return note
    } finally {
      if (letGo) remove()
    }
  }

  return {
    ...voice,
    /** The note to save, once its file is in the store. */
    upload: async (): Promise<VoiceNote> => {
      if (note) return note
      landing ??= send().finally(() => {
        landing = null
      })
      const sending = landing
      try {
        return await withTimeout(sending, VOICE_UPLOAD_TIMEOUT_MS, "voice upload")
      } catch (err) {
        // The request cannot be stopped, but the next try must not wait for it.
        if (landing === sending) landing = null
        throw err
      }
    },
    /** Not wanted any more: its file goes, even one that lands later. */
    discard: () => {
      letGo = true
      if (tried) remove()
    },
  }
}

export type VoiceFile = ReturnType<typeof createVoiceFile>
