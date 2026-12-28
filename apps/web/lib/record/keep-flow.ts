import type { SharedContent, SharingChoice } from "@/lib/data/moment-sharing"
import type { VoiceFile } from "@/lib/voice/voice-file"
import { momentDisplayName } from "@/lib/data/moment-row"
import { isRefusal, shareFailureOf, type ShareFailure } from "@/lib/data/moment-write-error"
import { isReadyToKeep } from "@/lib/sharing/ready"
import type { MomentAudience, PebbleSnap } from "@/lib/types"
import { keptHref } from "./kept"
import { clampName } from "./name"

/**
 * Keeping a moment (#1516, spec F1 to F12): the start page, then the moment
 * page, saved with one `save_moment` and, when someone else is to see it, one
 * `set_moment_audience`.
 *
 * Pure, so the pages, the name clamp, the EXIF seeding rule and the questions
 * the container keeps asking ("may this be kept?", "is there anything to
 * lose?") are tested without rendering. There is no autosave.
 */

/** Must stay module-level: the history hook stores indexes into it. */
export const KEEP_STEPS = ["start", "moment"] as const

export type KeepStep = (typeof KEEP_STEPS)[number]

/**
 * Where the attached photo is. `picking` is a pick being read before its
 * upload starts; `uploaded` is the only state that carries a snap.
 */
export type KeepPhoto = "none" | "picking" | "uploading" | "uploaded" | "failed"

export type KeepState = {
  step: KeepStep
  name: string
  description: string
  /** ISO string; whole-second truncation happens in the payload builder. */
  happenedAt: string
  /** Set by the person's own edit of the date: a photo's date never overrides it. */
  hasEditedDate: boolean
  /** True while the date on screen is the photo's. */
  seededFromPhoto: boolean
  photo: KeepPhoto
  snap: PebbleSnap | undefined
  /** Recorded, and kept with the moment: nothing of it is sent before. */
  voice: KeepVoice | null
}

/** What the page shows of it, and what the save needs: the same id and bytes at every try. */
export type KeepVoice = Pick<VoiceFile, "blob" | "durationMs" | "voiceId" | "upload" | "discard">

/** What `useCapturePhoto` reports. */
export type PhotoAction =
  | { type: "photo"; state: Exclude<KeepPhoto, "uploaded"> }
  | { type: "photo"; state: "uploaded"; snap: PebbleSnap }

export type KeepAction =
  | { type: "goTo"; step: KeepStep }
  /** A photo was chosen: it leads to the moment page. */
  | { type: "pick" }
  | { type: "setName"; value: string }
  | { type: "setDescription"; value: string }
  | { type: "setHappenedAt"; value: string }
  | { type: "applyCaptureDate"; value: string | null }
  | { type: "setVoice"; voice: KeepVoice | null }
  | PhotoAction

/** `?start=write` opens on the moment page. */
export function keepStart(raw: string | null): KeepStep {
  return raw === "write" ? "moment" : "start"
}

export function initialKeepState(now: Date = new Date(), start: KeepStep = "start"): KeepState {
  return {
    step: start,
    name: "",
    description: "",
    happenedAt: now.toISOString(),
    hasEditedDate: false,
    seededFromPhoto: false,
    photo: "none",
    snap: undefined,
    voice: null,
  }
}

/** Why the photo, or the lack of a name, holds the button back. */
export function keepBlocker(state: KeepState): "uploading" | "failed" | "needsName" | null {
  if (state.photo === "picking" || state.photo === "uploading") return "uploading"
  if (state.photo === "failed") return "failed"
  // Words alone cannot be kept: the server wants a name, a photo or a voice.
  const wordsAlone =
    state.photo === "none" && !state.voice && momentDisplayName(state.name) === null && state.description.trim() !== ""
  return wordsAlone ? "needsName" : null
}

/**
 * A moment needs a name, a photo or a voice, and a picked photo must have landed: one
 * still on its way, or failed, holds the button rather than being left behind.
 */
export function canKeep(state: KeepState, saving: boolean): boolean {
  if (saving || keepBlocker(state) !== null) return false
  return momentDisplayName(state.name) !== null || state.photo === "uploaded" || state.voice !== null
}

/** The one rule of the keep button, the Enter key and the close dialog. */
export function readyToKeep(state: KeepState, choice: SharingChoice, saving: boolean): boolean {
  return canKeep(state, saving) && isReadyToKeep(choice)
}

/** What the sharing choice knows about a moment not saved yet. */
export function keepContent(state: KeepState): SharedContent {
  return {
    hasPhoto: state.photo !== "none",
    hasText: momentDisplayName(state.name) !== null || state.description.trim() !== "",
    hasVoice: state.voice !== null,
  }
}

/**
 * Whether leaving has to ask. A picked photo counts whatever its upload is
 * doing; a date alone does not count.
 */
export function hasAnythingToKeep(state: KeepState): boolean {
  const { hasPhoto, hasText, hasVoice } = keepContent(state)
  return hasPhoto || hasText || hasVoice
}

/**
 * How leaving goes. `ask`: something on the page would be lost. `giveUp`:
 * nothing is left on it, but a save whose answer was lost may have kept a voice
 * removed since, which is taken back on the way. `go`: just leave.
 */
export function leaveHow(state: KeepState, lostVoice: boolean): "ask" | "giveUp" | "go" {
  if (hasAnythingToKeep(state)) return "ask"
  return lostVoice ? "giveUp" : "go"
}

type PhotoSteps = {
  /** The photo answer is the old photo's: a yes must not carry to another. */
  clearAnswer: () => void
}

/**
 * A photo chosen on the start page. Ignored while a save runs: the upload is
 * locked then, and the page must not say otherwise.
 */
export function pickPhoto(
  saving: boolean,
  file: File,
  steps: PhotoSteps & { dispatch: (action: KeepAction) => void; pick: (file: File) => void },
): void {
  if (saving) return
  steps.clearAnswer()
  steps.dispatch({ type: "pick" })
  steps.pick(file)
}

export function removePhoto(saving: boolean, steps: PhotoSteps & { remove: () => void }): void {
  if (saving) return
  steps.clearAnswer()
  steps.remove()
}

export function keepReducer(state: KeepState, action: KeepAction): KeepState {
  switch (action.type) {
    case "goTo":
      return { ...state, step: action.step }

    case "pick":
      return { ...state, step: "moment", photo: "picking", snap: undefined }

    case "setName":
      return { ...state, name: clampName(action.value) }

    case "setDescription":
      return { ...state, description: action.value }

    case "setVoice":
      return { ...state, voice: action.voice }

    case "setHappenedAt":
      return { ...state, happenedAt: action.value, hasEditedDate: true, seededFromPhoto: false }

    case "applyCaptureDate":
      // A date the user chose wins.
      if (state.hasEditedDate) return state
      // A re-pick without a readable capture date keeps the date on screen
      // (iOS) but stops crediting the photo, which no longer supplied it.
      if (!action.value) return state.seededFromPhoto ? { ...state, seededFromPhoto: false } : state
      return { ...state, happenedAt: action.value, seededFromPhoto: true }

    case "photo":
      return {
        ...state,
        photo: action.state,
        snap: action.state === "uploaded" ? action.snap : undefined,
        // Removing the photo keeps its date (iOS) but not the credit for it.
        seededFromPhoto: action.state === "none" ? false : state.seededFromPhoto,
      }
  }
}

/**
 * One press. The photo is the moment's as soon as the save succeeds, whatever
 * sharing then does, and a failed share never saves the moment again.
 */
export async function keepMoment(steps: {
  save: () => Promise<string>
  commit: () => void
  /** Absent when the moment is kept for its owner alone. */
  share?: (momentId: string) => Promise<void>
}): Promise<{ id: string; failure: ShareFailure | null }> {
  const id = (await steps.save()).toLowerCase()
  steps.commit()
  try {
    await steps.share?.(id)
  } catch (err) {
    console.error("[record] set_moment_audience failed", err)
    return { id, failure: shareFailureOf(err) }
  }
  return { id, failure: null }
}

/**
 * Try again after a failed share. A choice that has become Me since (the person
 * picked is gone) sends nothing: the moment is already its owner's alone.
 */
export async function shareAgain(
  level: MomentAudience,
  share: () => Promise<void>,
): Promise<"shared" | "onlyMe" | ShareFailure> {
  if (level === "secret") return "onlyMe"
  try {
    await share()
  } catch (err) {
    console.error("[record] set_moment_audience failed", err)
    return shareFailureOf(err)
  }
  return "shared"
}

/**
 * What to say of a save that failed with no page left: a lost answer, now or on
 * an earlier press, may hide a kept moment.
 */
export function unsavedNotice(err: unknown, lostBefore: boolean): "notKept" | "unchecked" {
  return !lostBefore && isRefusal(err) ? "notKept" : "unchecked"
}

/** A later failure does not prove an earlier share, whose answer was lost, never landed. */
export function afterLostAnswer(lostBefore: boolean, failure: ShareFailure): ShareFailure {
  return lostBefore ? "unconfirmed" : failure
}

/**
 * Where a kept moment leads: the kept page, in the flow's place. `leaveTo` is
 * where the person was going when asked to keep it, followed unless the share
 * failed: the kept page is where that is said and tried again.
 */
export function afterKeepHref(id: string, leaveTo: string | null, shared: boolean): { href: string; replace: boolean } {
  return leaveTo && shared ? { href: leaveTo, replace: false } : { href: keptHref(id, null), replace: true }
}
