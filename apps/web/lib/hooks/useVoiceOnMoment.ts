"use client"

import { useEffect, useState } from "react"
import { voiceSavePayload } from "@/lib/data/moment-payloads"
import { useMoments } from "@/lib/data/useMoments"
import { useLostSave } from "@/lib/hooks/useLostSave"
import { useVoiceCapture } from "@/lib/hooks/useVoiceCapture"
import type { Moment } from "@/lib/types"
import { createSheetEntry } from "@/lib/voice/sheet-entry"

/** Adds a voice to a moment already kept: saved when the recording stops. Back closes the recorder, not the page. */
export function useVoiceOnMoment(moment: Moment) {
  const { saveMoment } = useMoments()
  const saves = useLostSave()
  /** Saved in this visit, and not read back yet: no other voice is asked for over it. */
  const [kept, setKept] = useState(false)
  if (kept && moment.voice) setKept(false)

  const capture = useVoiceCapture({
    saves,
    madeMoment: false,
    keep: async (file) => {
      const note = await file.upload()
      await saves.send(note.id, () => saveMoment(voiceSavePayload(moment.id, note), { announceKarma: true }))
      setKept(true)
    },
  })
  const { phase, close, open: openCapture } = capture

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
    openCapture()
  }

  return { ...capture, open, kept }
}
