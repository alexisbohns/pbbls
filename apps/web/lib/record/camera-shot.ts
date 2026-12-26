import { captureSavePayload, type SaveMomentPayload } from "@/lib/data/moment-payloads"
import { momentErrorKey, type MomentErrorKey } from "@/lib/data/moment-write-error"
import type { PebbleSnap } from "@/lib/types"
import { unsavedNotice, type PhotoAction } from "./keep-flow"

/**
 * One shot of Home's camera (#1516, F5), pure: when it is saved, what is said
 * of it, and what Retry and Discard do. The file and its upload belong to
 * `useCapturePhoto`; the toast and the navigation to `CameraAction`.
 *
 * One shot at a time: until it is `idle` again, the camera takes no other.
 */
export type CameraPhase = "idle" | "uploading" | "uploadFailed" | "saving" | "saveFailed" | "kept"

export type CameraNotice =
  | { kind: "saving" }
  /** Stays until Retry or Discard. */
  | { kind: "failed"; reason: "upload" | MomentErrorKey }
  /** Kept after the person left Home. */
  | { kind: "kept"; momentId: string }
  /** The photo is let go of, and what is known of its moment. */
  | { kind: "lost"; notice: "notKept" | "unchecked" }

export type CameraSteps = {
  save: (payload: SaveMomentPayload) => Promise<string>
  retryUpload: () => void
  /** The files are the moment's. */
  commit: () => void
  /** Deletes the files, unless a moment holds them. */
  discard: () => void
  open: (momentId: string) => void
  /** Null takes the notice away. */
  tell: (notice: CameraNotice | null) => void
  onPhase: (phase: CameraPhase) => void
}

export function createCameraShot(steps: () => CameraSteps) {
  let phase: CameraPhase = "idle"
  let atHome = true
  let snap: PebbleSnap | null = null
  /** Undefined while the photo's own date is being read; null when it has none. */
  let date: string | null | undefined
  let pickedAt = ""
  let reason: "upload" | MomentErrorKey = "upload"
  // Once an answer is lost, no later refusal proves nothing was kept.
  let lostAnswer = false

  const enter = (next: CameraPhase) => {
    phase = next
    steps().onPhase(next)
  }
  const end = (notice: CameraNotice | null) => {
    snap = null
    enter("idle")
    steps().tell(notice)
  }
  const fail = (next: "uploadFailed" | "saveFailed", why: "upload" | MomentErrorKey) => {
    reason = why
    enter(next)
    steps().tell({ kind: "failed", reason })
  }
  const lost = (): CameraNotice => ({ kind: "lost", notice: lostAnswer ? "unchecked" : "notKept" })
  const undecided = () => phase === "uploadFailed" || phase === "saveFailed"

  const save = async () => {
    if (!snap || date === undefined || phase === "saving") return
    enter("saving")
    let momentId: string
    try {
      const payload = captureSavePayload({ name: "", happenedAt: date ?? pickedAt, snap })
      momentId = (await steps().save(payload)).toLowerCase()
    } catch (err) {
      console.error("[home] camera save_moment failed", err)
      lostAnswer = unsavedNotice(err, lostAnswer) === "unchecked"
      if (atHome) return fail("saveFailed", momentErrorKey(err))
      steps().discard()
      return end(lost())
    }
    steps().commit()
    if (!atHome) return end({ kind: "kept", momentId })
    // Not idle: the page is on its way out, and no other shot starts under it.
    enter("kept")
    steps().tell(null)
    steps().open(momentId)
  }

  return {
    picked: (now: Date) => {
      snap = null
      date = undefined
      pickedAt = now.toISOString()
      lostAnswer = false
      enter("uploading")
      steps().tell({ kind: "saving" })
    },
    dated: (iso: string | null) => {
      date = iso
      void save()
    },
    photo: (action: PhotoAction) => {
      if (action.state === "failed") fail("uploadFailed", "upload")
      if (action.state !== "uploaded") return
      snap = action.snap
      void save()
    },
    retry: () => {
      if (!undecided()) return
      steps().tell({ kind: "saving" })
      if (phase === "saveFailed") return void save()
      // The hook drops a date still being read with the try it belonged to.
      date ??= null
      enter("uploading")
      steps().retryUpload()
    },
    discard: () => {
      if (!undecided()) return
      steps().discard()
      end(lostAnswer ? lost() : null)
    },
    /** The notice was swept off the screen: a decision still to take comes back. */
    swept: () => {
      if (undecided()) steps().tell({ kind: "failed", reason })
    },
    arrived: () => {
      atHome = true
    },
    /** A save goes on; anything before it goes with the page, and its files with it. */
    left: () => {
      atHome = false
      if (phase !== "uploading" && !undecided()) return
      steps().discard()
      end(lost())
    },
  }
}
