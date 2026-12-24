"use client"

import { useEffect, useReducer, useRef } from "react"
import { useTranslations } from "next-intl"
import { VoiceControls } from "@/components/moment/VoiceControls"
import { VoiceRemove } from "@/components/moment/VoiceRemove"
import { useMoments } from "@/lib/data/useMoments"
import type { Moment } from "@/lib/types"
import { createLoadGate, initialPlayerState, playerReducer, voiceIsAllItHolds } from "@/lib/voice/player"

type VoiceRowProps = {
  moment: Moment
  onRemoved?: () => void
}

/**
 * A moment's voice note on its owner's page (#1730): listen, seek, remove. The
 * link is signed when Play is pressed, never at load.
 */
export function VoiceRow({ moment, onRemoved }: VoiceRowProps) {
  const t = useTranslations("voice")
  const { signVoice, removeVoice } = useMoments()
  const [state, dispatch] = useReducer(playerReducer, initialPlayerState)
  const audioRef = useRef<HTMLAudioElement>(null)
  const gateRef = useRef(createLoadGate())

  // Leaving the page stops the sound and outdates a load still in flight.
  useEffect(() => {
    const audio = audioRef.current
    const gate = gateRef.current
    return () => {
      gate.cancel()
      if (audio) unload(audio)
      dispatch({ type: "stop" })
    }
  }, [])

  const { voice } = moment
  if (!voice) return null

  const start = (audio: HTMLAudioElement) => {
    audio.play().catch((err: unknown) => {
      const name = err instanceof Error ? err.name : ""
      // Interrupted by a pause or an unload: whoever did that set the state.
      if (name === "AbortError") return
      console.warn("[voice] play refused", err)
      dispatch({ type: name === "NotAllowedError" ? "blocked" : "error" })
    })
  }

  const load = async (audio: HTMLAudioElement) => {
    const turn = gateRef.current.begin()
    if (turn === null) return
    dispatch({ type: "load" })
    // Safari only lets an element it was asked to load during a tap play later.
    unload(audio)
    try {
      const url = await signVoice(voice.storage_path)
      if (!gateRef.current.finish(turn)) return
      audio.src = url
      start(audio)
    } catch (err) {
      console.warn("[voice] could not load", err)
      if (gateRef.current.finish(turn)) dispatch({ type: "error" })
    }
  }

  const toggle = () => {
    const audio = audioRef.current
    if (!audio) return
    if (state.phase === "playing") audio.pause()
    else if (state.phase === "paused") start(audio)
    else void load(audio)
  }

  const seek = (positionMs: number) => {
    if (audioRef.current) audioRef.current.currentTime = positionMs / 1000
    dispatch({ type: "position", positionMs, durationMs: voice.duration_ms })
  }

  const remove = async () => {
    gateRef.current.cancel()
    if (audioRef.current) unload(audioRef.current)
    dispatch({ type: "stop" })
    await removeVoice(moment)
    onRemoved?.()
  }

  const isShared = moment.sharing !== null && moment.sharing.level !== "secret"

  return (
    <section aria-label={t("section")} className="flex flex-col gap-1 rounded-xl bg-surface px-4 py-2">
      <audio
        ref={audioRef}
        preload="none"
        onPlaying={() => dispatch({ type: "playing" })}
        onPause={() => dispatch({ type: "paused" })}
        onEnded={() => dispatch({ type: "ended" })}
        onError={(e) => {
          if (e.currentTarget.getAttribute("src")) dispatch({ type: "error" })
        }}
        onTimeUpdate={(e) =>
          dispatch({ type: "position", positionMs: e.currentTarget.currentTime * 1000, durationMs: voice.duration_ms })
        }
      />
      <VoiceControls
        state={state}
        durationMs={voice.duration_ms}
        onToggle={toggle}
        onSeek={seek}
      />
      {isShared && <p className="text-xs text-muted-foreground">{t("onlyYou")}</p>}
      <VoiceRemove needsName={voiceIsAllItHolds(moment)} onRemove={remove} />
    </section>
  )
}

/** Stops the element and forgets its source. */
function unload(audio: HTMLAudioElement) {
  audio.pause()
  audio.removeAttribute("src")
  audio.load()
}
