"use client"

import { useEffect, useRef, useState } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast, type ExternalToast } from "sonner"
import { Camera } from "@pbbls/icons"
import { useMoments } from "@/lib/data/useMoments"
import { useCapturePhoto } from "@/lib/hooks/useCapturePhoto"
import { createCameraShot, type CameraNotice, type CameraPhase, type CameraSteps } from "@/lib/record/camera-shot"
import { discardSnap, saveOnce } from "@/lib/record/keep-photo"
import { keptHref } from "@/lib/record/kept"
import { createTimedUpload } from "@/lib/record/timed-upload"
import { cn } from "@/lib/utils"
import { quickActionCell } from "./quick-action-cell"

/** A stalled upload must not hold the camera: past this, Retry and Discard. */
const UPLOAD_TIMEOUT_MS = 60_000

/** An updated toast keeps what the new one does not name, so each names everything. */
const PLAIN: ExternalToast = {
  action: undefined,
  cancel: undefined,
  classNames: undefined,
  duration: undefined,
  onDismiss: undefined,
}

/** Full-size buttons, on a line of their own under the words. */
const DECISION: ExternalToast["classNames"] = {
  toast: "flex-wrap",
  content: "min-w-[calc(100%-2rem)]!",
  // Beside Discard, which holds both to the right.
  actionButton: "ml-0! h-11! px-4!",
  cancelButton: "h-11! px-4!",
}

/**
 * Camera (#1384, spec D11; #1516, F5): the browser's camera or photo picker
 * behind the cell, then one bare moment with the photo, dated by its EXIF date
 * or now, opened on its kept page. The photo's upload, EXIF and cleanup rules
 * are `useCapturePhoto`'s, the shot's are `lib/record/camera-shot.ts`'s. The
 * cell waits while a shot is on its way or its failure is undecided.
 */
export function CameraAction() {
  const t = useTranslations("home.actions")
  const tCapture = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tCommon = useTranslations("common")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()
  const { saveMoment, uploadSnap, findMomentBySnap, removeSnapFiles } = useMoments()
  const [phase, setPhase] = useState<CameraPhase>("idle")

  // Made by the first event that needs it; its steps are read as they are then.
  const shotRef = useRef<ReturnType<typeof createCameraShot> | null>(null)
  const stepsRef = useRef<CameraSteps | null>(null)
  const uploadRef = useRef<ReturnType<typeof createTimedUpload> | null>(null)
  const toastRef = useRef<string | number | null>(null)

  const shot = () => {
    shotRef.current ??= createCameraShot(() => {
      if (!stepsRef.current) throw new Error("The camera has not been rendered")
      return stepsRef.current
    })
    return shotRef.current
  }

  const photo = useCapturePhoto({
    uploadSnap: (file, snapId) => {
      uploadRef.current ??= createTimedUpload(UPLOAD_TIMEOUT_MS)
      return uploadRef.current.run(
        snapId,
        () => uploadSnap(file, snapId),
        (snap) => void discardSnap({ findMomentBySnap, removeSnapFiles }, snap),
      )
    },
    findMomentBySnap,
    removeSnapFiles,
    locked: phase === "saving",
    onCaptureDate: (iso) => shot().dated(iso),
    onPhoto: (action) => shot().photo(action),
  })

  const tell = (notice: CameraNotice | null) => {
    const id = toastRef.current ?? undefined
    // The last word on a shot: the next one starts its own toast.
    if (notice === null || notice.kind === "kept" || notice.kind === "lost") toastRef.current = null
    if (notice === null) {
      if (id !== undefined) toast.dismiss(id)
      return
    }
    switch (notice.kind) {
      case "saving":
        toastRef.current = toast.loading(t("cameraSaving"), { ...PLAIN, id })
        return
      case "failed": {
        const shown = toast.error(notice.reason === "upload" ? t("cameraFailed") : tErrors(notice.reason), {
          ...PLAIN,
          id,
          duration: Infinity,
          classNames: DECISION,
          action: {
            label: tCommon("retry"),
            onClick: (event) => {
              // Sonner closes the toast on a press; this one goes on to say "saving".
              event.preventDefault()
              shot().retry()
            },
          },
          cancel: {
            label: tFlow("discard"),
            onClick: () => {
              // Sonner closes this toast itself: anything left to say needs another.
              toastRef.current = null
              shot().discard()
            },
          },
          onDismiss: () => {
            if (toastRef.current !== shown) return
            toastRef.current = null
            shot().swept()
          },
        })
        toastRef.current = shown
        return
      }
      case "kept":
        toast.success(t("cameraSaved"), {
          ...PLAIN,
          id,
          action: { label: t("nameIt"), onClick: () => router.push(keptHref(notice.momentId, "camera")) },
        })
        return
      case "lost":
        toast.error(tCapture(notice.notice), { ...PLAIN, id })
    }
  }

  useEffect(() => {
    stepsRef.current = {
      save: (payload) => saveOnce({ saveMoment, findMomentBySnap }, payload),
      retryUpload: photo.retry,
      commit: photo.commit,
      discard: () => {
        photo.discard()
        uploadRef.current?.letGo()
      },
      open: (momentId) => router.push(keptHref(momentId, "camera")),
      tell,
      onPhase: (next) => setPhase(next),
    }
  })

  useEffect(() => {
    shotRef.current?.arrived()
    return () => shotRef.current?.left()
  }, [])

  const busy = phase !== "idle"

  return (
    <label className={cn(quickActionCell(0), busy ? "opacity-60" : "cursor-pointer")}>
      <input
        type="file"
        accept="image/*"
        capture="environment"
        className="sr-only"
        disabled={busy}
        onChange={(e) => {
          const file = e.target.files?.[0]
          e.target.value = ""
          if (!file) return
          shot().picked(new Date())
          photo.pick(file)
        }}
      />
      <Camera className="size-7" />
      <span>{t("camera")}</span>
    </label>
  )
}
