"use client"

import { useId } from "react"
import { Loader2 } from "lucide-react"
import { CameraFocus, Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { M3Switch } from "@/components/m3/M3Switch"
import { SharingOption } from "@/components/sharing/SharingOption"
import { isPhotoAnswerLoading, mustPickPhoto, photoAnswerValue, type PhotoAnswer } from "@/lib/data/moment-sharing"

/**
 * The Complete flow is outside the `.m3` island, where the switch's roles have
 * no value: they are set here from the tokens every screen has.
 */
export const SWITCH_ROLES =
  "[--m3-on-primary:var(--primary-foreground)] [--m3-on-primary-container:var(--primary)] [--m3-outline:var(--muted-foreground)] [--m3-primary:var(--primary)] [--m3-surface-container-highest:var(--muted)]"

type PhotoQuestionProps = {
  answer: PhotoAnswer
  disabled?: boolean
  onAnswer: (share: boolean) => void
}

/** "Share the photo too": two choices with none selected the first time, a switch after. */
export function PhotoQuestion({ answer, disabled, onAnswer }: PhotoQuestionProps) {
  const t = useTranslations("sharing")
  const id = useId()
  const value = photoAnswerValue(answer)

  if (isPhotoAnswerLoading(answer)) {
    return <Loader2 className="mx-auto size-5 animate-spin text-muted-foreground" aria-label={t("loading")} />
  }

  if (!mustPickPhoto(answer)) {
    return (
      <label className="flex min-h-12 items-center justify-between gap-4 rounded-xl border border-border bg-card p-3 text-sm font-medium">
        {t("photoShare")}
        <M3Switch
          checked={value === true}
          disabled={disabled}
          onCheckedChange={(checked) => onAnswer(checked)}
          className={SWITCH_ROLES}
        />
      </label>
    )
  }

  return (
    <fieldset className="flex flex-col gap-2" aria-describedby={`${id}-hint`}>
      <legend className="mb-2 text-sm font-medium">{t("photo")}</legend>
      <SharingOption
        name={id}
        label={t("photoShare")}
        icon={CameraFocus}
        checked={value === true}
        disabled={disabled}
        onSelect={() => onAnswer(true)}
      />
      <SharingOption
        name={id}
        label={t("photoKeep")}
        icon={Lock}
        checked={value === false}
        disabled={disabled}
        onSelect={() => onAnswer(false)}
      />
      <p id={`${id}-hint`} className="text-xs text-muted-foreground">
        {t("photoFirstTime")}
      </p>
    </fieldset>
  )
}
