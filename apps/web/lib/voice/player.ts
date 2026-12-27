import { momentDisplayName } from "@/lib/data/moment-row"
import type { Moment } from "@/lib/types"

// ---------------------------------------------------------------------------
// The voice player's rules (#1730), apart from the `<audio>` element so they
// are tested without a DOM. The total shown is always the stored `duration_ms`:
// a browser recording may report an infinite duration of its own.
// ---------------------------------------------------------------------------

export type PlayerPhase = "idle" | "loading" | "playing" | "paused" | "failed"

export type PlayerState = { phase: PlayerPhase; positionMs: number }

export type PlayerAction =
  /** Play or Retry pressed with nothing loaded: a link is being signed. */
  | { type: "load" }
  | { type: "playing" }
  /** The browser would not start by itself: the next tap does. */
  | { type: "blocked" }
  | { type: "paused" }
  | { type: "position"; positionMs: number; durationMs: number }
  | { type: "ended" }
  | { type: "error" }
  | { type: "stop" }

export const initialPlayerState: PlayerState = { phase: "idle", positionMs: 0 }

export function playerReducer(state: PlayerState, action: PlayerAction): PlayerState {
  const { phase } = state
  const loaded = phase === "playing" || phase === "paused"
  switch (action.type) {
    case "load":
      return phase === "idle" || phase === "failed" ? { phase: "loading", positionMs: 0 } : state
    case "playing":
      return phase === "failed" ? state : { ...state, phase: "playing" }
    case "blocked":
      return phase === "loading" ? { ...state, phase: "paused" } : state
    case "paused":
      // Not from `loading`: the previous source may still be saying it stopped.
      return phase === "playing" ? { ...state, phase: "paused" } : state
    case "position": {
      if (!loaded) return state
      const ms = Number.isFinite(action.positionMs) ? action.positionMs : 0
      return { ...state, positionMs: Math.min(Math.max(ms, 0), action.durationMs) }
    }
    case "ended":
      return loaded ? initialPlayerState : state
    case "error":
      return loaded || phase === "loading" ? { phase: "failed", positionMs: 0 } : state
    case "stop":
      return initialPlayerState
  }
}

export type TapIntent = "load" | "replay" | "pause" | "resume" | "none"

/**
 * What a tap on the one button does. `hasSource` says the element still holds a
 * signed link: after the end it is played again rather than signed again.
 */
export function tapIntent(phase: PlayerPhase, hasSource: boolean): TapIntent {
  switch (phase) {
    case "idle":
      return hasSource ? "replay" : "load"
    case "loading":
      return "none"
    case "playing":
      return "pause"
    case "paused":
      return "resume"
    case "failed":
      return "load"
  }
}

/**
 * What a refused `play()` means. `isCurrent` is false once our own unload or
 * cancel outdated it: nothing changes. Otherwise an interruption from outside,
 * or autoplay rules, leave the link loaded for the next tap.
 */
export function afterPlayRefused(errorName: string, isCurrent: boolean): "blocked" | "error" | null {
  if (!isCurrent) return null
  return errorName === "AbortError" || errorName === "NotAllowedError" ? "blocked" : "error"
}

/** "0:42". Whole seconds, rounded down. */
export function voiceTime(ms: number): string {
  const seconds = Number.isFinite(ms) && ms > 0 ? Math.floor(ms / 1000) : 0
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, "0")}`
}

/**
 * One load at a time, and only the one still wanted may start playing: `cancel`
 * (leaving the page, removing the voice) outdates whatever is in flight.
 */
export function createLoadGate() {
  let turn = 0
  let busy = false
  return {
    /** The new load's number, or null while one is already running. */
    begin(): number | null {
      if (busy) return null
      busy = true
      turn += 1
      return turn
    },
    /** Whether the load that just settled is still wanted. */
    finish(load: number): boolean {
      if (!busy || load !== turn) return false
      busy = false
      return true
    },
    /** The latest load's number, for a `play()` that starts no new one. */
    current(): number {
      return turn
    },
    /** Whether nothing has outdated this load, finished or not. */
    isCurrent(load: number): boolean {
      return load === turn
    },
    cancel(): void {
      busy = false
      turn += 1
    },
  }
}

/** A moment needs a name or a photo once its voice is gone (`moment_empty`). */
export function voiceIsAllItHolds(moment: Pick<Moment, "name" | "snaps">): boolean {
  return momentDisplayName(moment.name) === null && moment.snaps.length === 0
}
