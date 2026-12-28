"use client"

import { useState, type ReactNode } from "react"
import { useTranslations } from "next-intl"
import { MomentFields } from "@/components/record/keep/MomentFields"
import { VoiceRow } from "@/components/moment/VoiceRow"
import { PhotoFrame } from "@/components/record/keep/PhotoFrame"
import type { useKeptFields } from "@/lib/data/useKeptFields"
import type { Moment } from "@/lib/types"

type KeptFieldsProps = {
  moment: Moment
  fields: ReturnType<typeof useKeptFields>
  locked: boolean
  onVoiceRemoved: () => void
  notice?: ReactNode
  children?: ReactNode
}

/** The photo or the voice kept at once, and what can be said of it: each field saves as it is left (F5). */
export function KeptFields({ moment, fields, locked, onVoiceRemoved, notice, children }: KeptFieldsProps) {
  const t = useTranslations("moment.read")
  // Each save reads the moment again and signs its photo again: the first URL
  // stays, or the original would be downloaded after every field.
  const snapId = moment.snaps[0]?.id
  const [signed, setSigned] = useState({ snapId, url: moment.instants[0] })
  if (signed.snapId !== snapId || (!signed.url && moment.instants[0])) {
    setSigned({ snapId, url: moment.instants[0] })
  }
  const photo = signed.url

  return (
    <MomentFields
      draft={fields.draft}
      photo={(frame) =>
        photo ? (
          <PhotoFrame {...frame} src={photo} alt={t("photoAlt")} />
        ) : (
          moment.voice && (
            <VoiceRow key={moment.voice.id} moment={moment} asksName small={frame.small} onRemoved={onVoiceRemoved} />
          )
        )
      }
      locked={locked}
      onEdit={fields.edit}
      onPickDate={(happenedAt) => {
        fields.edit({ happenedAt })
        void fields.flush()
      }}
      // Closes the keyboard, and leaving the field saves it.
      onNameEnter={(field) => field.blur()}
      onLeaveField={() => void fields.flush()}
      notice={notice}
    >
      {/* The voice takes the photo's place, or its own under the words. */}
      {photo && moment.voice && <VoiceRow key={moment.voice.id} moment={moment} asksName onRemoved={onVoiceRemoved} />}
      {children}
    </MomentFields>
  )
}
