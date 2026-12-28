/**
 * The store takes MP4 only and the phones expect AAC in it, so the microphone
 * shows only in a browser that records exactly that (#1910).
 */
export const VOICE_MIME = "audio/mp4;codecs=mp4a.40.2"

export function canRecordVoice(isTypeSupported: ((type: string) => boolean) | undefined): boolean {
  return isTypeSupported?.(VOICE_MIME) ?? false
}

type MediaWindow = {
  MediaRecorder?: { isTypeSupported?: (type: string) => boolean }
  /** Absent outside a secure page. */
  navigator?: { mediaDevices?: { getUserMedia?: unknown } }
}

/** This browser has a microphone to ask for, and writes what the phones can play. */
export function hasRecorder(browser: MediaWindow): boolean {
  if (typeof browser.navigator?.mediaDevices?.getUserMedia !== "function") return false
  return canRecordVoice((type) => browser.MediaRecorder?.isTypeSupported?.(type) ?? false)
}

/** The person, their browser or their system said no. Anything else is a microphone missing or taken. */
export function isMicrophoneRefused(err: unknown): boolean {
  return err instanceof Error && (err.name === "NotAllowedError" || err.name === "SecurityError")
}
