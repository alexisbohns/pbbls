"use client"

import { useEffect, useReducer, useRef, type ComponentProps } from "react"
import { registerPlayer } from "@/lib/voice/hush"
import { afterPlayRefused, createLoadGate, initialPlayerState, playerReducer, tapIntent } from "@/lib/voice/player"

/**
 * One `<audio>` element and the rules of `lib/voice/player.ts`. `getUrl` is
 * asked when Play is pressed, never at load. Spread `audio` on the element.
 */
export function useVoicePlayer(durationMs: number, getUrl: () => Promise<string>) {
  const [state, dispatch] = useReducer(playerReducer, initialPlayerState)
  const audioRef = useRef<HTMLAudioElement>(null)
  const gateRef = useRef(createLoadGate())

  // Leaving the page stops the sound and outdates a load still in flight.
  useEffect(() => {
    const audio = audioRef.current
    const gate = gateRef.current
    const halt = () => {
      gate.cancel()
      if (audio) unload(audio)
      dispatch({ type: "stop" })
    }
    // A recording that starts must not hear it, nor one about to load.
    const unregister = registerPlayer(() => {
      if (audio?.hasAttribute("src")) audio.pause()
      else halt()
    })
    return () => {
      unregister()
      halt()
    }
  }, [])

  const start = (audio: HTMLAudioElement, turn: number) => {
    audio.play().catch((err: unknown) => {
      const name = err instanceof Error ? err.name : ""
      const type = afterPlayRefused(name, gateRef.current.isCurrent(turn))
      if (!type) return
      console.warn("[voice] play refused", err)
      dispatch({ type })
    })
  }

  const load = async (audio: HTMLAudioElement) => {
    const turn = gateRef.current.begin()
    if (turn === null) return
    dispatch({ type: "load" })
    // Safari only lets an element it was asked to load during a tap play later.
    unload(audio)
    try {
      const url = await getUrl()
      if (!gateRef.current.finish(turn)) return
      audio.src = url
      start(audio, turn)
    } catch (err) {
      console.warn("[voice] could not load", err)
      if (gateRef.current.finish(turn)) dispatch({ type: "error" })
    }
  }

  const toggle = () => {
    const audio = audioRef.current
    if (!audio) return
    switch (tapIntent(state.phase, audio.hasAttribute("src"))) {
      case "load":
        void load(audio)
        break
      case "replay":
        // Through `loading`, so that an expired link fails like any other.
        dispatch({ type: "load" })
        start(audio, gateRef.current.current())
        break
      case "resume":
        start(audio, gateRef.current.current())
        break
      case "pause":
        audio.pause()
        break
      case "none":
        break
    }
  }

  /** Cancels a load still in flight, forgetting the link. */
  const stop = () => {
    gateRef.current.cancel()
    if (audioRef.current) unload(audioRef.current)
    dispatch({ type: "stop" })
  }

  /** Nothing may start, or keep sounding, behind a dialog. */
  const interrupt = () => {
    if (state.phase === "loading") stop()
    else audioRef.current?.pause()
  }

  const seek = (positionMs: number) => {
    if (audioRef.current) audioRef.current.currentTime = positionMs / 1000
    dispatch({ type: "position", positionMs, durationMs })
  }

  const audio: ComponentProps<"audio"> = {
    preload: "none",
    onPlaying: () => dispatch({ type: "playing" }),
    onPause: () => dispatch({ type: "paused" }),
    onEnded: () => dispatch({ type: "ended" }),
    onError: (e) => {
      if (e.currentTarget.getAttribute("src")) dispatch({ type: "error" })
    },
    onTimeUpdate: (e) => dispatch({ type: "position", positionMs: e.currentTarget.currentTime * 1000, durationMs }),
  }

  return { state, audioRef, audio, toggle, seek, stop, interrupt }
}

/** Stops the element and forgets its source. */
function unload(audio: HTMLAudioElement) {
  audio.pause()
  audio.removeAttribute("src")
  audio.load()
}
