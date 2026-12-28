"use client"

import { useEffect, useRef } from "react"
import { useTranslations } from "next-intl"
import { VoiceControls } from "@/components/moment/VoiceControls"
import { VoiceRemove } from "@/components/moment/VoiceRemove"
import { useVoicePlayer } from "@/lib/hooks/useVoicePlayer"
import type { KeepVoice } from "@/lib/record/keep-flow"

type StagedVoiceProps = {
  voice: KeepVoice
  /** It is on its way: it cannot go any more. */
  locked: boolean
  onRemove: () => void
}

/** A voice recorded on the moment page, waiting for the button: listen, or remove. */
export function StagedVoice({ voice, locked, onRemove }: StagedVoiceProps) {
  const t = useTranslations("voice")
  const url = useRef<string | null>(null)
  const { state, audioRef, audio, toggle, seek, stop, interrupt } = useVoicePlayer(voice.durationMs, async () => (url.current ??= URL.createObjectURL(voice.blob)))

  useEffect(
    () => () => {
      if (url.current) URL.revokeObjectURL(url.current)
      url.current = null
    },
    [],
  )

  return (
    <section aria-label={t("section")} className="flex w-full shrink-0 flex-col gap-1 rounded-xl bg-surface px-4 py-2">
      <audio ref={audioRef} {...audio} />
      <VoiceControls state={state} durationMs={voice.durationMs} onToggle={toggle} onSeek={seek} />
      {!locked && (
        <VoiceRemove
          needsName={false}
          onOpen={interrupt}
          onRemove={async () => {
            stop()
            onRemove()
          }}
        />
      )}
    </section>
  )
}
