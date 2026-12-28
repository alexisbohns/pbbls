"use client"

import { useEffect, useState, useSyncExternalStore } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { useMoments } from "@/lib/data/useMoments"
import { useVoiceRecorder } from "@/lib/hooks/useVoiceRecorder"
import { useWarnBeforeUnload } from "@/lib/hooks/useWarnBeforeUnload"
import { createVoiceCapture } from "@/lib/voice/capture"
import { createVoiceFile, type VoiceFile } from "@/lib/voice/voice-file"

type VoiceCaptureOptions = {
  /** What stopping does with the voice. Rejects when it is not kept. */
  keep: (file: VoiceFile, to: string | null) => Promise<void>
  /** Closed with nothing kept; `to` is where the person was going, if anywhere. */
  onLeave?: (to: string | null) => void
}

/** `lib/voice/capture.ts` for one page: the recorder on screen, and what becomes of the voice. */
export function useVoiceCapture(options: VoiceCaptureOptions) {
  const t = useTranslations("voice.recorder")
  const { uploadVoice, removeVoiceFiles } = useMoments()
  const { state: recording, recorder, level } = useVoiceRecorder()

  const [capture] = useState(() => createVoiceCapture(recorder))
  useEffect(() => {
    capture.use({
      // One id per recording, whatever the number of tries.
      makeFile: (voice) =>
        createVoiceFile({ ...voice, voiceId: crypto.randomUUID() }, () => ({ uploadVoice, removeVoiceFiles })),
      keep: options.keep,
      onLeave: (to) => options.onLeave?.(to),
      onLost: () => toast.error(t("lost")),
    })
  })
  useEffect(() => capture.attach(), [capture])
  const phase = useSyncExternalStore(capture.subscribe, capture.phase, () => "closed" as const)

  useWarnBeforeUnload(phase === "open" ? recording.status === "recording" : phase !== "closed")

  const { start, stop, close, keep, discard } = capture
  return { phase, recording, level, start, stop, close, keep, discard }
}

export type VoiceCaptureControls = ReturnType<typeof useVoiceCapture>
