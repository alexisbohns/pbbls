"use client"

import { useEffect, useState } from "react"
import { useMoments } from "@/lib/data/useMoments"
import { createLostSave } from "@/lib/voice/lost-save"

/** `lib/voice/lost-save.ts` for one page. */
export function useLostSave() {
  const { findVoiceHolder, saveMoment, deleteMoment, removeVoiceFile } = useMoments()
  const [saves] = useState(createLostSave)
  useEffect(() => saves.use({ findVoiceHolder, saveMoment, deleteMoment, removeVoiceFile }))
  return saves
}
