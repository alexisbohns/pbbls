"use client"

import { useRef } from "react"
import { VoiceRow } from "@/components/moment/VoiceRow"
import { AddVoiceButton } from "@/components/record/voice/AddVoiceButton"
import { VoiceSheet } from "@/components/record/voice/VoiceSheet"
import { useCanRecordVoice } from "@/lib/hooks/useVoiceRecorder"
import { useVoiceOnMoment } from "@/lib/hooks/useVoiceOnMoment"
import type { Moment } from "@/lib/types"

/** The opened moment's voice: to listen to, or to add when there is none and the browser can record. */
export function MomentVoice({ moment }: { moment: Moment }) {
  const canRecord = useCanRecordVoice()
  const capture = useVoiceOnMoment(moment)
  const canAdd = canRecord && !capture.kept
  const place = useRef<HTMLDivElement>(null)

  return (
    <>
      {(moment.voice || canAdd) && (
        <div ref={place} className="mt-6">
          {/* Keyed by the recording: its player never carries over to another. */}
          {moment.voice ? <VoiceRow key={moment.voice.id} moment={moment} /> : <AddVoiceButton onPress={capture.open} />}
        </div>
      )}
      {/* The row that opened it gives its place to the voice. */}
      <VoiceSheet capture={capture} finalFocus={() => place.current?.querySelector("button") ?? true} />
    </>
  )
}
