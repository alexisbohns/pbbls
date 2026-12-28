import type { VoiceRecorderMachine } from "./recorder"
import type { RecordedVoice, VoiceFile } from "./voice-file"

/**
 * `open`: the recorder is on screen, whatever it is doing. `question`: closed
 * with something said, keep or discard? `failed`: said, and not kept yet.
 */
export type CapturePhase = "closed" | "open" | "question" | "keeping" | "failed"

type Recorder = Pick<VoiceRecorderMachine, "state" | "subscribe" | "start" | "stop" | "reset">

/** What the page does with the voice. */
export type CaptureHandlers = {
  makeFile: (voice: Omit<RecordedVoice, "voiceId">) => VoiceFile
  /** Rejects when the voice is not kept. `to` is where the person was going when asked. */
  keep: (file: VoiceFile, to: string | null) => Promise<void>
  /** Closed with nothing kept. */
  onLeave: (to: string | null) => void
  /** Not wanted: the voice goes, and all that a try to keep it may have left. */
  discard: (file: VoiceFile) => void
  /** The voice could not be kept, and there is no page left to say so. */
  onLost: (file: VoiceFile) => void
}

/**
 * A voice, from the tap on the microphone until it is kept or thrown away
 * (#1910). Stopping keeps it. Closing never loses what was said silently: it
 * stops, and asks. One that could not be kept stays in memory, with its file,
 * for Retry.
 */
export function createVoiceCapture(recorder: Recorder) {
  let page: CaptureHandlers | null = null
  let phase: CapturePhase = "closed"
  let file: VoiceFile | null = null
  /** The person is on their way out: what is said is asked about, not kept. */
  let closing = false
  let leaveTo: string | null = null
  let attached = false
  const listeners = new Set<() => void>()

  const enter = (next: CapturePhase) => {
    phase = next
    listeners.forEach((listener) => listener())
  }

  const leave = () => {
    const to = leaveTo
    if (file) page?.discard(file)
    file = null
    closing = false
    leaveTo = null
    enter("closed")
    recorder.reset()
    page?.onLeave(to)
  }

  const keep = async () => {
    if (!file || !page || phase === "keeping") return
    const to = leaveTo
    closing = false
    leaveTo = null
    enter("keeping")
    try {
      await page.keep(file, to)
    } catch (err) {
      console.error("[voice] not kept", err)
      if (attached) enter("failed")
      else page.onLost(file)
      return
    }
    file = null
    enter("closed")
    recorder.reset()
  }

  const onRecording = () => {
    if (phase !== "open" || !page) return
    const recording = recorder.state()
    if (recording.status === "done") {
      const { blob, durationMs, startedAt } = recording
      file = page.makeFile({ blob, durationMs, startedAt })
      if (closing) enter("question")
      else void keep()
    } else if (closing && recording.status === "failed") {
      // Something was said, and nothing came of it: that is said, not hidden.
      closing = false
      leaveTo = null
    } else if (closing && recording.status !== "recording") leave()
  }

  return {
    phase: () => phase,
    subscribe: (listener: () => void) => {
      listeners.add(listener)
      return () => {
        listeners.delete(listener)
      }
    },
    /** The page's latest handlers. */
    use: (handlers: CaptureHandlers) => {
      page = handlers
    },
    /** While the page is there; returns what to do when it goes. */
    attach: () => {
      attached = true
      const stopListening = recorder.subscribe(onRecording)
      return () => {
        attached = false
        stopListening()
        if ((phase === "question" || phase === "failed") && file) page?.onLost(file)
      }
    },
    /** The tap on the page's microphone. */
    open: () => {
      if (phase !== "closed") return
      enter("open")
      recorder.start()
    },
    /** The recorder's own button. A late press, on a recorder that is closing, opens nothing. */
    again: () => {
      if (phase === "open") recorder.start()
    },
    isOpen: () => phase !== "closed",
    /** Stops and keeps. */
    stop: () => recorder.stop(),
    /** ✕, Escape, Back, or a link to `to`. Answers whether the recorder is still there. */
    close: (to: string | null = null): boolean => {
      if (phase === "closed") return false
      if (phase === "keeping" || phase === "question" || closing) return true
      leaveTo = to
      if (phase === "failed") {
        enter("question")
        return true
      }
      if (recorder.state().status !== "recording") {
        leave()
        return false
      }
      closing = true
      recorder.stop()
      return true
    },
    /** Retry, and "keep" when asked. */
    keep: () => void keep(),
    discard: () => {
      if (phase === "question" || phase === "failed") leave()
    },
  }
}

export type VoiceCapture = ReturnType<typeof createVoiceCapture>
