"use client"

import { useEffect, useState, useSyncExternalStore } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { useMoments } from "@/lib/data/useMoments"
import { useVoiceRecorder } from "@/lib/hooks/useVoiceRecorder"
import { useWarnBeforeUnload } from "@/lib/hooks/useWarnBeforeUnload"
import { createVoiceCapture } from "@/lib/voice/capture"
import type { LostSave } from "@/lib/voice/lost-save"
import { createVoiceFile, type VoiceFile } from "@/lib/voice/voice-file"

type VoiceCaptureOptions = {
  /** What `keep` sent and was never answered. */
  saves: LostSave
  /** `keep` makes a moment of the voice, which can go with it. Otherwise only the voice goes. */
  madeMoment: boolean
  /** What stopping does with the voice. Rejects when it is not kept. */
  keep: (file: VoiceFile, to: string | null) => Promise<void>
  /** Closed with nothing kept; `to` is where the person was going, if anywhere. */
  onLeave?: (to: string | null) => void
}

/** `lib/voice/capture.ts` for one page: the recorder on screen, and what becomes of the voice. */
export function useVoiceCapture(options: VoiceCaptureOptions) {
  const t = useTranslations("voice.recorder")
  const tMoment = useTranslations("record.capture")
  const { uploadVoice, removeVoiceFile } = useMoments()
  const { state: recording, recorder, level } = useVoiceRecorder()

  const [capture] = useState(() => createVoiceCapture(recorder))
  useEffect(() => {
    capture.use({
      // One id per recording, whatever the number of tries.
      makeFile: (voice) =>
        createVoiceFile({ ...voice, voiceId: crypto.randomUUID() }, () => ({ uploadVoice, removeVoiceFile })),
      keep: options.keep,
      onLeave: (to) => options.onLeave?.(to),
      discard: (file) => {
        if (!options.saves.has(file.voiceId)) return file.discard()
        void options.saves.undo(options.madeMoment).then((undone) => {
          if (undone === "unknown") toast.error(tMoment("unchecked"))
        })
      },
      onLost: (file) => {
        // It may be there: neither thrown away nor said to be lost.
        if (options.saves.has(file.voiceId)) return void toast.error(tMoment("unchecked"))
        file.discard()
        toast.error(t("lost"))
      },
    })
  })
  useEffect(() => capture.attach(), [capture])
  const phase = useSyncExternalStore(capture.subscribe, capture.phase, () => "closed" as const)

  useWarnBeforeUnload(phase === "open" ? recording.status === "recording" : phase !== "closed")

  const { open, again, stop, close, keep, discard, isOpen } = capture
  return { phase, recording, level, open, again, stop, close, keep, discard, isOpen }
}

export type VoiceCaptureControls = ReturnType<typeof useVoiceCapture>
