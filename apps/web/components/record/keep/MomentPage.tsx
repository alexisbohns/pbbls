"use client"

import { useTranslations } from "next-intl"
import { KeepHeader } from "@/components/record/keep/KeepHeader"
import { KeepPhotoPreview } from "@/components/record/keep/KeepPhotoPreview"
import { MomentFields } from "@/components/record/keep/MomentFields"
import { MomentScreenBar } from "@/components/record/keep/MomentScreen"
import { AddVoiceButton } from "@/components/record/voice/AddVoiceButton"
import { StagedVoice } from "@/components/record/voice/StagedVoice"
import { KeepBar } from "@/components/sharing/KeepBar"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { onlyNamed } from "@/lib/record/kept"
import { canKeep, keepBlocker, readyToKeep, type KeepAction, type KeepState } from "@/lib/record/keep-flow"

type MomentPageProps = {
  state: KeepState
  previewUrl: string | undefined
  controls: SharingChoiceControls
  /** A save is in flight. */
  saving: boolean
  saveError: string | null
  /** True after "Just write": arriving from a photo does not steal focus. */
  focusName: boolean
  dispatch: (action: KeepAction) => void
  onRetryPhoto: () => void
  onRemovePhoto: () => void
  /** Absent where the browser cannot record a voice. */
  onAddVoice?: () => void
  onRemoveVoice: () => void
  onKeep: () => void
  /** Absent when the flow opened on this page. */
  onBack?: () => void
  onClose: () => void
}

/** The moment page (F3): photo, name, when, a few words, then who sees it at the button. */
export function MomentPage(props: MomentPageProps) {
  const { state, previewUrl, controls, saving, dispatch } = props
  const t = useTranslations("record.capture")
  const tPhoto = useTranslations("record.flow.photo")
  const tErrors = useTranslations("moment.errors")

  const { open: keyboardOpen } = useKeyboardOpen()
  const locked = saving
  const ready = readyToKeep(state, controls.choice, locked)

  const blocker = keepBlocker(state)
  const note =
    blocker === "uploading" ? (
      <span className="text-muted-foreground">{tPhoto("blockedUploading")}</span>
    ) : blocker === "failed" ? (
      tPhoto("blockedFailed")
    ) : blocker === "needsName" ? (
      tErrors("momentEmpty")
    ) : (
      // An older failure must not cover what holds the button now.
      ((ready ? props.saveError : null) ?? undefined)
    )

  return (
    <>
      <KeepHeader title={t("momentTitle")} onBack={props.onBack} onClose={props.onClose} backDisabled={locked} />

      <MomentFields
        draft={state}
        photo={(frame) =>
          previewUrl && (
            <KeepPhotoPreview
              {...frame}
              previewUrl={previewUrl}
              photo={state.photo}
              disabled={locked}
              onRetry={props.onRetryPhoto}
              onRemove={props.onRemovePhoto}
            />
          )
        }
        seededFromPhoto={state.seededFromPhoto}
        locked={locked}
        focusName={props.focusName}
        onEdit={({ name, description }) => {
          if (name !== undefined) dispatch({ type: "setName", value: name })
          if (description !== undefined) dispatch({ type: "setDescription", value: description })
        }}
        onPickDate={(value) => dispatch({ type: "setHappenedAt", value })}
        onNameEnter={() => ready && props.onKeep()}
      >
        <div data-voice className="flex shrink-0 flex-col empty:hidden">
          {state.voice ? (
            <StagedVoice key={state.voice.voiceId} voice={state.voice} locked={locked} onRemove={props.onRemoveVoice} />
          ) : (
            props.onAddVoice && (
              // Over the keyboard, keeps the field focused: closing it first would move the row from under the finger.
              <div onMouseDown={(event) => keyboardOpen && event.preventDefault()} className="flex flex-col">
                <AddVoiceButton disabled={locked} onPress={props.onAddVoice} />
              </div>
            )
          )}
        </div>
      </MomentFields>

      <MomentScreenBar>
        <KeepBar
          controls={controls}
          momentId={null}
          verb="keep"
          nameOnly={onlyNamed(state)}
          blocked={!canKeep(state, false)}
          note={note}
          busy={locked}
          onPress={props.onKeep}
        />
      </MomentScreenBar>
    </>
  )
}
