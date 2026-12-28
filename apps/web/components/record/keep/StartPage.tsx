"use client"

import { useRef } from "react"
import { CameraFocus, Microphone } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { KeepHeader } from "@/components/record/keep/KeepHeader"
import { KeepPhotoPreview } from "@/components/record/keep/KeepPhotoPreview"
import { Button } from "@/components/ui/button"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { pickedPhotos } from "@/lib/record/batch"
import { hasAnythingToKeep, type KeepState } from "@/lib/record/keep-flow"

type StartPageProps = {
  state: KeepState
  previewUrl: string | undefined
  onPick: (file: File) => void
  /** Two or more, which only an empty page asks for. */
  onPickSeveral: (files: readonly File[]) => void
  onRetryPhoto: () => void
  onRemovePhoto: () => void
  /** "Just write", or "Continue" once there is something. */
  onWrite: () => void
  /** Absent where the browser cannot record a voice. */
  onRecord?: () => void
  onClose: () => void
}

/** "Start with a picture" (F1): the photo area, and writing without one. */
export function StartPage(props: StartPageProps) {
  const { state, previewUrl } = props
  const t = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tPhoto = useTranslations("record.flow.photo")
  const tVoice = useTranslations("voice.recorder")
  const input = useRef<HTMLInputElement>(null)
  const openPicker = () => input.current?.click()
  // Several photos leave no room for what is typed or picked already.
  const several = !hasAnythingToKeep(state)

  return (
    <>
      <KeepHeader title={t("newTitle")} onClose={props.onClose} />
      <h2 className="font-heading text-3xl font-semibold text-balance">{t("startTitle")}</h2>

      {previewUrl ? (
        <div className="flex flex-col gap-3">
          <KeepPhotoPreview
            previewUrl={previewUrl}
            photo={state.photo}
            onRetry={props.onRetryPhoto}
            onRemove={props.onRemovePhoto}
            onReplace={openPicker}
          />
          {state.photo === "failed" && (
            <p role="alert" className="text-center text-sm text-destructive">
              {tPhoto("failed")}
            </p>
          )}
        </div>
      ) : (
        <button
          type="button"
          onClick={openPicker}
          className="flex min-h-64 w-full flex-1 cursor-pointer flex-col items-center justify-center gap-2 rounded-3xl border-2 border-dashed border-muted-foreground/30 text-muted-foreground transition-colors outline-none hover:border-muted-foreground/50 hover:bg-muted/30 focus-visible:ring-2 focus-visible:ring-ring"
        >
          <CameraFocus className={PBBLS_ICON_SIZE.hero} />
          <span className="text-sm font-medium">{tPhoto(several ? "addSeveral" : "add")}</span>
        </button>
      )}

      <input
        ref={input}
        type="file"
        accept="image/*"
        multiple={several}
        className="hidden"
        aria-hidden="true"
        tabIndex={-1}
        onChange={(e) => {
          const picked = pickedPhotos([...(e.target.files ?? [])])
          e.target.value = ""
          if (!picked) return
          if ("one" in picked) props.onPick(picked.one)
          else props.onPickSeveral(picked.several)
        }}
      />

      <div className="mt-auto flex gap-2.5 pb-[calc(2rem+var(--safe-area-bottom))]">
        <Button
          type="button"
          variant="secondary"
          onClick={props.onWrite}
          className="h-13 flex-1 rounded-full text-base font-semibold"
        >
          {several ? t("justWrite") : tFlow("continue")}
        </Button>
        {/* With a photo waiting, the voice is added on the next page. */}
        {several && props.onRecord && (
          <Button
            type="button"
            variant="secondary"
            aria-label={tVoice("record")}
            onClick={props.onRecord}
            className="size-13 rounded-full"
          >
            <Microphone className={PBBLS_ICON_SIZE.inline} />
          </Button>
        )}
      </div>
    </>
  )
}
