import type { PreparedVoice } from "./repackage"
import { isMicrophoneRefused } from "./record-support"
import {
  keptDuration,
  NO_RECORDING,
  recordingReducer,
  untilNextSecond,
  VOICE_MIN_MS,
  VOICE_STOP_MS,
  type Recording,
  type RecordingAction,
} from "./recording"

/** Reads how loud the microphone is, from 0 to 1. */
export type LevelMeter = { read(): number; close(): void }

/** What the recorder needs of a browser. */
export type RecorderDeps = {
  getUserMedia(): Promise<MediaStream>
  createRecorder(stream: MediaStream): Pick<MediaRecorder, "state" | "start" | "stop" | "addEventListener">
  createMeter(stream: MediaStream): LevelMeter
  now(): number
  /** Runs `run` later, unless the returned function is called first. */
  after(ms: number, run: () => void): () => void
  isPageHidden(): boolean
  /** The page is hidden or closed; returns how to stop listening. */
  onPageLeft(listener: () => void): () => void
  prepare(raw: Blob, measuredMs: number): Promise<PreparedVoice>
  /** Pauses any voice that is playing. */
  hush(): void
}

/** How long a stopped recorder may take to hand over what it holds. */
const LAST_WORDS_MS = 3000

/** One press of the microphone. */
type Take = {
  /** What to undo when it ends: tracks, timers, listeners. */
  undo: (() => void)[]
  meter: LevelMeter | null
  stop: () => void
}

/**
 * One voice at a time, from the tap to a file ready to upload (#1910). However
 * a recording ends, what was said is kept: a full minute, a hidden page and a
 * lost microphone all stop it the way the button does. The microphone is
 * released as soon as it is over.
 */
export function createVoiceRecorder(deps: RecorderDeps) {
  let state: Recording = NO_RECORDING
  /** Set until the file is ready, so that no second one starts meanwhile. */
  let current: Take | null = null
  const listeners = new Set<() => void>()

  const dispatch = (action: RecordingAction) => {
    const next = recordingReducer(state, action)
    if (next === state) return
    state = next
    listeners.forEach((listener) => listener())
  }

  const release = (take: Take) => {
    take.undo.splice(0).forEach((undo) => undo())
    take.meter = null
  }
  const end = (take: Take, action: RecordingAction) => {
    release(take)
    if (current !== take) return
    current = null
    dispatch(action)
  }

  const record = (take: Take, stream: MediaStream) => {
    const recorder = deps.createRecorder(stream)
    const chunks: Blob[] = []
    let startedAt = 0
    let heldMs: number | null = null
    let over = false
    const when = new Date().toISOString()

    const finish = async () => {
      if (over) return
      over = true
      heldMs ??= deps.now() - startedAt
      release(take)
      if (heldMs < VOICE_MIN_MS) return end(take, { type: "tooShort" })
      const raw = new Blob(chunks)
      if (raw.size === 0) return end(take, { type: "failed" })
      const { blob, durationMs } = await deps.prepare(raw, heldMs)
      const kept = keptDuration(durationMs)
      end(take, kept === null ? { type: "tooShort" } : { type: "done", blob, durationMs: kept, startedAt: when })
    }

    take.stop = () => {
      if (heldMs !== null) return
      heldMs = deps.now() - startedAt
      take.undo.push(
        deps.after(LAST_WORDS_MS, () => {
          console.warn("[voice] the recorder never said it stopped")
          void finish()
        }),
      )
      // A lost microphone has stopped it already, and its data is on the way.
      if (recorder.state !== "inactive") recorder.stop()
    }

    recorder.addEventListener("dataavailable", (event) => {
      if (event.data.size > 0) chunks.push(event.data)
    })
    recorder.addEventListener("stop", () => void finish())
    recorder.addEventListener("error", (event) => {
      console.warn("[voice] the recorder failed", event)
      take.stop()
    })
    stream.getTracks().forEach((track) => track.addEventListener("ended", () => take.stop()))

    recorder.start()
    startedAt = deps.now()
    take.undo.push(deps.onPageLeft(() => take.stop()))
    take.undo.push(deps.after(VOICE_STOP_MS, () => take.stop()))

    let cancelTick = () => {}
    const tick = () => {
      const elapsedMs = deps.now() - startedAt
      if (elapsedMs >= VOICE_STOP_MS) return
      if (elapsedMs > 0) dispatch({ type: "elapsed", elapsedMs })
      cancelTick = deps.after(untilNextSecond(elapsedMs), tick)
    }
    dispatch({ type: "granted" })
    tick()
    take.undo.push(() => cancelTick())
  }

  const ask = async (take: Take) => {
    let stream: MediaStream
    try {
      stream = await deps.getUserMedia()
    } catch (err) {
      console.warn("[voice] no microphone", err)
      return end(take, { type: isMicrophoneRefused(err) ? "denied" : "failed" })
    }
    take.undo.push(() => stream.getTracks().forEach((track) => track.stop()))
    // Closed while the browser was asking, or granted out of sight.
    if (current !== take || deps.isPageHidden()) return end(take, { type: "reset" })
    try {
      const meter = deps.createMeter(stream)
      take.meter = meter
      take.undo.push(() => meter.close())
    } catch (err) {
      console.warn("[voice] no level to draw", err)
    }
    try {
      record(take, stream)
    } catch (err) {
      console.warn("[voice] could not record", err)
      end(take, { type: "failed" })
    }
  }

  return {
    state: () => state,
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => {
        listeners.delete(listener)
      }
    },
    /** How loud it is right now: 0 when nothing is recorded. */
    level: () => current?.meter?.read() ?? 0,
    /** Asks for the microphone and records. Nothing while one is under way. */
    start: () => {
      if (current) return
      deps.hush()
      current = { undo: [], meter: null, stop: () => {} }
      dispatch({ type: "ask" })
      void ask(current)
    },
    /** Stops and keeps. */
    stop: () => current?.stop(),
    /** Drops everything, and lets go of the microphone. */
    reset: () => {
      const take = current
      current = null
      if (take) release(take)
      dispatch({ type: "reset" })
    },
  }
}

export type VoiceRecorderMachine = ReturnType<typeof createVoiceRecorder>
