"use client"

import { useId } from "react"
import { useTranslations } from "next-intl"
import { AUDIENCE_ICONS } from "@/components/sharing/audience"
import { PeoplePicker } from "@/components/sharing/PeoplePicker"
import { PhotoQuestion } from "@/components/sharing/PhotoQuestion"
import { SharingOption } from "@/components/sharing/SharingOption"
import { useSharingSummary } from "@/components/sharing/useSharingSummary"
import { asksPhoto, MOMENT_AUDIENCES, needsPeople } from "@/lib/data/moment-sharing"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { faceNames } from "@/lib/sharing/faces"
import { nothingWords } from "@/lib/sharing/nothing-words"
import { saveWords } from "@/lib/sharing/save-words"

type SharingChoicesProps = {
  controls: SharingChoiceControls
  disabled?: boolean
}

/**
 * The four choices (#1850), the people under "Some people", the photo question
 * when it applies, and what is missing or would not show. Shared by the sharing
 * sheet and the Complete flow, so the two never drift.
 */
export function SharingChoices({ controls, disabled }: SharingChoicesProps) {
  const t = useTranslations("sharing")
  const summary = useSharingSummary()
  const name = useId()
  const { choice, people } = controls
  const picked = choice.level === "people" ? choice.connectionIds : []
  const nothing = nothingWords(choice, saveWords(controls.sharing, faceNames(picked, people.connections, t("someone"))))

  return (
    <div className="flex flex-col gap-4">
      <div role="radiogroup" aria-label={t("title")} className="flex flex-col gap-2">
        {MOMENT_AUDIENCES.map((level) => (
          <SharingOption
            key={level}
            name={name}
            label={t(`level.${level}`)}
            detail={
              level === "public"
                ? t("levelDetail.public")
                : level === "people" && choice.level === "people" && !needsPeople(choice) && !people.loading && !people.failed
                  ? summary(controls.sharing, people.connections)
                  : undefined
            }
            icon={AUDIENCE_ICONS[level]}
            checked={choice.level === level}
            disabled={disabled}
            onSelect={() => controls.choose(level)}
          />
        ))}
      </div>

      {choice.level === "people" && (
        <PeoplePicker
          people={people}
          selectedIds={choice.connectionIds}
          disabled={disabled}
          onToggle={controls.toggle}
        />
      )}

      {asksPhoto(choice) && <PhotoQuestion answer={choice.photo} disabled={disabled} onAnswer={controls.answerPhoto} />}

      <div className="flex flex-col gap-1 text-sm text-muted-foreground" aria-live="polite">
        {needsPeople(choice) && <p>{t("pickSomeone")}</p>}
        {nothing && <p>{t(nothing.key, "values" in nothing ? nothing.values : undefined)}</p>}
        <p>{t("alwaysPrivate")}</p>
      </div>
    </div>
  )
}
