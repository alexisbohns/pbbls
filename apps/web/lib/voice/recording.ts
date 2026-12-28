// ---------------------------------------------------------------------------
// The rules of a recording (#1910): its limits, what the screen counts, and
// the states it goes through. What drives them is `recorder.ts`.
// ---------------------------------------------------------------------------

/** What the server accepts and the screen says. */
export const VOICE_MAX_MS = 60_000
/** When the recorder stops: past 60 s, Android can cut the end. */
export const VOICE_STOP_MS = 59_500
export const VOICE_MIN_MS = 1_000

export type Recording =
  | { status: "idle" | "asking" | "denied" | "failed" | "tooShort" }
  | { status: "recording"; elapsedMs: number }
  /** `startedAt`, an ISO string, is when the moment happened. */
  | { status: "done"; blob: Blob; durationMs: number; startedAt: string }

export type RecordingAction =
  /** The microphone is asked for. */
  | { type: "ask" }
  | { type: "granted" }
  | { type: "denied" }
  /** No microphone, one already taken, or a recording that gave nothing. */
  | { type: "failed" }
  | { type: "elapsed"; elapsedMs: number }
  | { type: "tooShort" }
  | { type: "done"; blob: Blob; durationMs: number; startedAt: string }
  | { type: "reset" }

export const NO_RECORDING: Recording = { status: "idle" }

export function recordingReducer(state: Recording, action: RecordingAction): Recording {
  const { status } = state
  const live = status === "asking" || status === "recording"
  switch (action.type) {
    case "ask":
      return live ? state : { status: "asking" }
    case "granted":
      return status === "asking" ? { status: "recording", elapsedMs: 0 } : state
    case "denied":
      return status === "asking" ? { status: "denied" } : state
    case "failed":
      return live ? { status: "failed" } : state
    case "elapsed":
      return status === "recording" ? { status, elapsedMs: action.elapsedMs } : state
    case "tooShort":
      return status === "recording" ? { status: "tooShort" } : state
    case "done": {
      const { blob, durationMs, startedAt } = action
      return status === "recording" ? { status: "done", blob, durationMs, startedAt } : state
    }
    case "reset":
      return NO_RECORDING
  }
}

/** Between 1 000 and 60 000, or null when too short: the server refuses anything else. */
export function keptDuration(measuredMs: number): number | null {
  const ms = Math.round(measuredMs)
  return ms < VOICE_MIN_MS ? null : Math.min(ms, VOICE_MAX_MS)
}

/** Seconds left on screen, rounded up: 1:00 at the start, 0:00 at the stop. */
export function secondsLeft(elapsedMs: number): number {
  return Math.max(Math.ceil((VOICE_STOP_MS - elapsedMs) / 1000), 0)
}

/** How long until the number on screen changes. */
export function untilNextSecond(elapsedMs: number): number {
  return VOICE_STOP_MS - elapsedMs - (secondsLeft(elapsedMs) - 1) * 1000
}

/** How loud a slice of sound is, from 0 to 1. Speech stays far under full scale, so it is stretched. */
export function loudness(samples: Float32Array): number {
  if (samples.length === 0) return 0
  const power = samples.reduce((sum, sample) => sum + sample * sample, 0) / samples.length
  return Math.min(Math.sqrt(power) * 4, 1)
}
