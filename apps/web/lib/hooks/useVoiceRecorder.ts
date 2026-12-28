"use client"

import { useEffect, useState, useSyncExternalStore } from "react"
import { hushVoices } from "@/lib/voice/hush"
import { hasRecorder, VOICE_MIME } from "@/lib/voice/record-support"
import { createVoiceRecorder, type LevelMeter, type RecorderDeps } from "@/lib/voice/recorder"
import { loudness, NO_RECORDING } from "@/lib/voice/recording"
import { prepareVoice } from "@/lib/voice/repackage"

/** A full minute stays under the bucket's 1 MB, and Windows' own AAC encoder goes no lower. */
const BITS_PER_SECOND = 96_000

function createMeter(stream: MediaStream): LevelMeter {
  const context = new AudioContext()
  if (context.state === "suspended") context.resume().catch((err: unknown) => console.warn("[voice] no level to draw", err))
  const analyser = context.createAnalyser()
  analyser.fftSize = 512
  context.createMediaStreamSource(stream).connect(analyser)
  const samples = new Float32Array(analyser.fftSize)
  return {
    read: () => {
      analyser.getFloatTimeDomainData(samples)
      return loudness(samples)
    },
    close: () => void context.close().catch((err: unknown) => console.warn("[voice] could not close the level meter", err)),
  }
}

function onPageLeft(listener: () => void): () => void {
  const onVisibility = () => {
    if (document.visibilityState === "hidden") listener()
  }
  document.addEventListener("visibilitychange", onVisibility)
  window.addEventListener("pagehide", listener)
  return () => {
    document.removeEventListener("visibilitychange", onVisibility)
    window.removeEventListener("pagehide", listener)
  }
}

const browser: RecorderDeps = {
  getUserMedia: () => navigator.mediaDevices.getUserMedia({ audio: true }),
  createRecorder: (stream) => new MediaRecorder(stream, { mimeType: VOICE_MIME, audioBitsPerSecond: BITS_PER_SECOND }),
  createMeter,
  now: () => performance.now(),
  after: (ms, run) => {
    const timer = window.setTimeout(run, ms)
    return () => window.clearTimeout(timer)
  },
  isPageHidden: () => document.visibilityState === "hidden",
  onPageLeft,
  prepare: prepareVoice,
  hush: hushVoices,
}

/**
 * The browser's recorder, for one component: `lib/voice/recorder.ts` has the
 * rules. `level` is read, frame by frame, by whoever draws it: it renders nothing.
 */
export function useVoiceRecorder() {
  const [recorder] = useState(() => createVoiceRecorder(browser))
  const state = useSyncExternalStore(recorder.subscribe, recorder.state, () => NO_RECORDING)

  // Leaving lets go of the microphone.
  useEffect(() => () => recorder.reset(), [recorder])

  return { state, recorder, level: recorder.level, start: recorder.start, stop: recorder.stop, reset: recorder.reset }
}

const never = () => () => {}

/** Whether to show a microphone. False on the server, and in the first render that takes over from it. */
export function useCanRecordVoice(): boolean {
  return useSyncExternalStore(never, () => hasRecorder(window), () => false)
}
