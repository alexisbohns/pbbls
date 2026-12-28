"use client"

import { useEffect, useRef, type ReactNode } from "react"
import { Loader2 } from "lucide-react"
import { Lock, Microphone, StopCircle } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { LevelLine } from "@/components/record/voice/LevelLine"
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import type { VoiceCaptureControls } from "@/lib/hooks/useVoiceCapture"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { cn } from "@/lib/utils"
import { voiceTime } from "@/lib/voice/player"
import { secondsLeft, VOICE_MAX_MS } from "@/lib/voice/recording"

type VoiceRecorderProps = Omit<VoiceCaptureControls, "open" | "close" | "isOpen">

/**
 * The recorder (#1910): one line that follows the voice, the time left, one
 * button. It takes the start page's whole screen, and a sheet everywhere else
 * (`VoiceSheet`). Its frame closes it, and this asks what becomes of the voice.
 */
export function VoiceRecorder({ phase, recording, level, again, stop, keep, discard }: VoiceRecorderProps) {
  const t = useTranslations("voice.recorder")
  const tCommon = useTranslations("common")
  const tFlow = useTranslations("record.flow")

  const keepRef = useRef<HTMLButtonElement>(null)
  const roundRef = useRef<HTMLButtonElement>(null)
  const retryRef = useRef<HTMLButtonElement>(null)
  // The round button and Retry take each other's place: the focus follows.
  useEffect(() => {
    if (phase === "failed") retryRef.current?.focus({ preventScroll: true })
    if (phase === "keeping") roundRef.current?.focus({ preventScroll: true })
  }, [phase])

  const { status } = recording
  const live = phase === "open" && status === "recording"
  // From the end of the recording to the end of the save, whatever the file takes to be ready.
  const busy = phase === "keeping"
  const asking = phase === "open" && status === "asking"
  const problem =
    phase === "open" && (status === "denied" || status === "failed" || status === "tooShort") ? t(status) : null
  // The time left, then how long the voice is.
  const said = recording.status === "done"
  const time = voiceTime(said ? recording.durationMs : live ? secondsLeft(recording.elapsedMs) * 1000 : VOICE_MAX_MS)

  return (
    <div className="flex flex-1 flex-col items-center gap-6">
      <div className="flex w-full flex-1 flex-col items-center justify-center gap-6 py-6">
        <p className="text-center font-heading text-3xl font-medium text-balance italic">{t("prompt")}</p>
        <LevelLine live={live} level={level} />
        <div className="flex flex-col items-center gap-2">
          {/* Not announced: it changes every second. */}
          <p role="timer" aria-live="off" className="font-mono text-5xl font-bold tabular-nums">
            {time}
          </p>
          <p className={cn("text-sm text-muted-foreground", said && "invisible")}>{asking ? t("asking") : t("upTo")}</p>
        </div>
        <p role="status" className="sr-only">
          {live ? t("started") : busy ? t("keeping") : phase === "question" ? t("stopped") : null}
        </p>
        {problem && (
          <p role="alert" className="max-w-sm text-center text-sm text-destructive">
            {problem}
          </p>
        )}
      </div>

      <p className="flex w-full items-center gap-3 rounded-xl bg-surface px-4 py-2.5 text-sm">
        <Lock className={cn(PBBLS_ICON_SIZE.inline, "shrink-0 text-primary")} />
        <span>{t.rich("stays", { b: (words: ReactNode) => <strong>{words}</strong> })}</span>
      </p>

      {phase === "failed" ? (
        <div className="flex w-full flex-col gap-3">
          <p role="alert" className="text-center text-sm text-destructive">
            {t("notKept")}
          </p>
          <div className="flex gap-3">
            <Button variant="outline" onClick={discard} className="h-13 flex-1 rounded-full text-base font-semibold">
              {tFlow("discard")}
            </Button>
            <Button ref={retryRef} onClick={keep} className="h-13 flex-1 rounded-full text-base font-semibold">
              {tCommon("retry")}
            </Button>
          </div>
        </div>
      ) : (
        // One element throughout, so that the focus never drops.
        <Button
          ref={roundRef}
          aria-label={live ? t("stop") : busy ? t("keeping") : t("record")}
          aria-disabled={asking || busy || undefined}
          onClick={live ? stop : again}
          className="size-21 rounded-full aria-disabled:opacity-60"
        >
          {busy ? (
            <Loader2 className="size-7 animate-spin motion-reduce:animate-none" aria-hidden />
          ) : live ? (
            <StopCircle className="size-9" />
          ) : (
            <Microphone className="size-9" />
          )}
        </Button>
      )}

      {/* Escape answers nothing: the voice is kept, or thrown away on purpose. */}
      <AlertDialog open={phase === "question"}>
        <AlertDialogContent
          size="sm"
          initialFocus={keepRef}
          // What had the focus before may have given its place.
          finalFocus={() => roundRef.current ?? retryRef.current ?? true}
          className="z-[70]"
        >
          <AlertDialogHeader>
            <AlertDialogTitle>{t("question")}</AlertDialogTitle>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <Button variant="destructive" className="min-h-11" onClick={discard}>
              {tFlow("discard")}
            </Button>
            <Button ref={keepRef} className="min-h-11" onClick={keep}>
              {t("keep")}
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
