"use client"

import { useEffect, useState } from "react"
import { voiceSavePayload } from "@/lib/data/moment-payloads"
import { useMoments } from "@/lib/data/useMoments"
import { useVoiceCapture } from "@/lib/hooks/useVoiceCapture"
import { createSheetEntry } from "@/lib/voice/sheet-entry"

/** Adds a voice to a moment already kept: saved when the recording stops. Back closes the recorder, not the page. */
export function useVoiceOnMoment(momentId: string) {
  const { saveMoment } = useMoments()
  const capture = useVoiceCapture({
    keep: async (file) => {
      await saveMoment(voiceSavePayload(momentId, await file.upload()))
    },
  })
  const { phase, close, start } = capture

  const [entry] = useState(() =>
    createSheetEntry(
      () => window.history,
      () => window.location.pathname,
    ),
  )
  useEffect(() => {
    const onPopState = (event: PopStateEvent) => entry.pop(event.state, () => close())
    window.addEventListener("popstate", onPopState)
    return () => window.removeEventListener("popstate", onPopState)
  }, [entry, close])
  useEffect(() => {
    if (phase === "closed") entry.close()
  }, [phase, entry])

  /** The tap that opens the recorder is the one that asks for the microphone. */
  const open = () => {
    entry.open()
    start()
  }

  return { ...capture, open }
}
