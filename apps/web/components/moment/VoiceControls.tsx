import { Loader2, Pause, Play } from "lucide-react"
import { useTranslations } from "next-intl"
import { Button } from "@/components/ui/button"
import { voiceTime, type PlayerState } from "@/lib/voice/player"

type VoiceControlsProps = {
  state: PlayerState
  durationMs: number
  /** Play, pause, or Retry after a failure. */
  onToggle: () => void
  onSeek: (positionMs: number) => void
}

/** The play button, the seek bar and the time of one recording. */
export function VoiceControls({ state, durationMs, onToggle, onSeek }: VoiceControlsProps) {
  const t = useTranslations("voice")
  const tCommon = useTranslations("common")
  const { phase, positionMs } = state

  if (phase === "failed") {
    return (
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p role="alert" className="text-sm text-destructive">
          {t("unavailable")}
        </p>
        {/* Focus follows the button that was just pressed, which this replaces. */}
        <Button autoFocus variant="secondary" className="min-h-11 px-4" onClick={onToggle}>
          {tCommon("retry")}
        </Button>
      </div>
    )
  }

  const time = t("timeOf", { elapsed: voiceTime(positionMs), total: voiceTime(durationMs) })
  const label = phase === "loading" ? t("loading") : phase === "playing" ? t("pause") : t("play")

  return (
    <div className="flex items-center gap-3">
      <Button size="icon" className="size-11 rounded-full" aria-label={label} onClick={onToggle}>
        {phase === "loading" ? (
          <Loader2 className="size-5 animate-spin motion-reduce:animate-none" aria-hidden />
        ) : phase === "playing" ? (
          <Pause className="size-5" aria-hidden />
        ) : (
          <Play className="size-5" aria-hidden />
        )}
      </Button>
      <input
        type="range"
        min={0}
        max={durationMs}
        step="any"
        value={positionMs}
        disabled={phase !== "playing" && phase !== "paused"}
        aria-label={t("seek")}
        aria-valuetext={time}
        onChange={(e) => onSeek(Number(e.target.value))}
        className="h-11 min-w-0 flex-1 accent-primary"
      />
      <span className="shrink-0 text-xs tabular-nums text-muted-foreground">{time}</span>
    </div>
  )
}
