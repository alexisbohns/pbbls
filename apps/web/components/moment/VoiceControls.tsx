import { Loader2, Pause, Play } from "lucide-react"
import { useTranslations } from "next-intl"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"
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

  const failed = phase === "failed"
  const loading = phase === "loading"
  const time = t("timeOf", { elapsed: voiceTime(positionMs), total: voiceTime(durationMs) })
  const label = loading ? t("loading") : phase === "playing" ? t("pause") : t("play")

  return (
    <div className="flex items-center gap-3">
      {/* One element in every phase, Retry included, so focus never drops. */}
      <Button
        variant={failed ? "secondary" : "default"}
        className={cn("h-11 min-w-11 rounded-full", failed ? "order-last px-4" : "w-11")}
        aria-label={failed ? undefined : label}
        aria-disabled={loading || undefined}
        onClick={onToggle}
      >
        {failed ? (
          tCommon("retry")
        ) : loading ? (
          <Loader2 className="size-5 animate-spin motion-reduce:animate-none" aria-hidden />
        ) : phase === "playing" ? (
          <Pause className="size-5" aria-hidden />
        ) : (
          <Play className="size-5" aria-hidden />
        )}
      </Button>
      {failed ? (
        <p role="alert" className="min-w-0 flex-1 text-sm text-destructive">
          {t("unavailable")}
        </p>
      ) : (
        <>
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
        </>
      )}
    </div>
  )
}
