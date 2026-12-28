"use client"

import { useTranslations } from "next-intl"
import { VoiceControls } from "@/components/moment/VoiceControls"
import { VoiceRemove } from "@/components/moment/VoiceRemove"
import { useMoments } from "@/lib/data/useMoments"
import { useVoicePlayer } from "@/lib/hooks/useVoicePlayer"
import type { Moment } from "@/lib/types"
import { cn } from "@/lib/utils"
import { voiceIsAllItHolds } from "@/lib/voice/player"

type VoiceRowProps = {
  moment: Moment
  /** On one line, over an on-screen keyboard. What is playing goes on. */
  small?: boolean
  /** The page asks for the name itself: "Remove voice" comes with it, and nothing stands in its place. */
  asksName?: boolean
  onRemoved?: () => void
}

/**
 * A moment's voice note on its owner's page (#1730): listen, seek, remove. The
 * link is signed when Play is pressed, never at load.
 */
export function VoiceRow({ moment, small, asksName, onRemoved }: VoiceRowProps) {
  const t = useTranslations("voice")
  const { signVoice, removeVoice } = useMoments()
  const { voice } = moment
  const { state, audioRef, audio, toggle, seek, stop, interrupt } = useVoicePlayer(voice?.duration_ms ?? 0, async () => {
    if (!voice) throw new Error("no voice to sign")
    return signVoice(voice.storage_path)
  })
  if (!voice) return null

  const remove = async () => {
    stop()
    await removeVoice(moment)
    onRemoved?.()
  }

  const isShared = moment.sharing !== null && moment.sharing.level !== "secret"

  return (
    <section
      aria-label={t("section")}
      // Keeps the field focused: closing the keyboard first would move the row from under the finger.
      onMouseDown={(event) => small && event.preventDefault()}
      className={cn("flex w-full shrink-0 flex-col gap-1 rounded-xl bg-surface px-4 py-2", small && "px-2 py-1.5")}
    >
      <audio ref={audioRef} {...audio} />
      <VoiceControls
        state={state}
        durationMs={voice.duration_ms}
        onToggle={toggle}
        onSeek={seek}
        recordedAt={small ? moment.happened_at : undefined}
      />
      {!small && isShared && <p className="text-xs text-muted-foreground">{t("onlyYou")}</p>}
      {!small && <VoiceRemove needsName={voiceIsAllItHolds(moment)} asksName={asksName} onOpen={interrupt} onRemove={remove} />}
    </section>
  )
}
