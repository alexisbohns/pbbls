"use client"

import { useId, useState, type KeyboardEvent } from "react"
import { useLocale, useTranslations } from "next-intl"
import { Calendar } from "lucide-react"
import { DatePickerDialog } from "@/components/record/DatePickerDialog"
import { KeepHeader } from "@/components/record/keep/KeepHeader"
import { KeepPhotoPreview } from "@/components/record/keep/KeepPhotoPreview"
import { KeepBar } from "@/components/sharing/KeepBar"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { canKeep, keepBlocker, readyToKeep, type KeepAction, type KeepState } from "@/lib/record/keep-flow"
import { NAME_LIMIT } from "@/lib/record/name"
import { cn } from "@/lib/utils"

type MomentPageProps = {
  state: KeepState
  previewUrl: string | undefined
  controls: SharingChoiceControls
  /** Which button started the save in flight. */
  saving: "save" | "complete" | null
  saveError: string | null
  /** True after "Just write": arriving from a photo does not steal focus. */
  focusName: boolean
  dispatch: (action: KeepAction) => void
  onRetryPhoto: () => void
  onRemovePhoto: () => void
  onKeep: (then: "save" | "complete") => void
  /** Absent when the flow opened on this page. */
  onBack?: () => void
  onClose: () => void
}

/** The counter stays out of the way until the end is in sight. */
const COUNTDOWN_FROM = 15
/** What the rest of the page leaves of the screen, between 120 and 220 px. */
const PHOTO_HEIGHT = "h-[clamp(7.5rem,calc(100dvh-40rem-var(--safe-area-top)-var(--safe-area-bottom)),13.75rem)]"
const LABEL = "text-xs font-semibold text-muted-foreground"

/** The moment page (F3): photo, name, when, a few words, then who sees it at the button. */
export function MomentPage(props: MomentPageProps) {
  const { state, previewUrl, controls, saving, dispatch } = props
  const t = useTranslations("record.capture")
  const tPhoto = useTranslations("record.flow.photo")
  const tErrors = useTranslations("moment.errors")
  const locale = useLocale()
  const { open, inset } = useKeyboardOpen()
  const nameId = useId()
  const wordsId = useId()
  const whenId = useId()
  const dateId = useId()
  // The picker reads its date when mounted: a new key for each opening.
  const [picker, setPicker] = useState({ open: false, key: 0 })

  const locked = saving !== null
  const ready = readyToKeep(state, controls.choice, locked)
  const date = new Date(state.happenedAt)
  const when = new Intl.DateTimeFormat(locale, {
    weekday: "short",
    day: "numeric",
    month: "short",
    year: date.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date)
  const remaining = NAME_LIMIT - state.name.length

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

  const keepOnEnter = (event: KeyboardEvent<HTMLInputElement>) => {
    // Enter that confirms an IME composition is not a submit; Safari reports it as keyCode 229.
    if (event.key !== "Enter" || event.nativeEvent.isComposing || event.keyCode === 229) return
    event.preventDefault()
    if (ready) props.onKeep("save")
  }

  return (
    <>
      <KeepHeader title={t("momentTitle")} onBack={props.onBack} onClose={props.onClose} backDisabled={locked} />

      {/* The scrolling part, between the header and the bar. Its side and top room keeps focus rings whole. */}
      <div
        className="group relative -mx-4 -my-1 flex flex-1 flex-col gap-3.5 px-4 py-1 [@media(min-height:35rem)]:min-h-0 [@media(min-height:35rem)]:overflow-y-auto"
        // Room for the keyboard, so the last field can be scrolled above the line.
        style={open ? { paddingBottom: inset } : undefined}
      >
        <div className="flex flex-wrap items-center gap-3">
          {previewUrl && (
            <KeepPhotoPreview
              previewUrl={previewUrl}
              photo={state.photo}
              small={open}
              heightClass={PHOTO_HEIGHT}
              disabled={locked}
              onRetry={props.onRetryPhoto}
              onRemove={props.onRemovePhoto}
            />
          )}
          <div className={cn("flex flex-col", open ? "min-w-0 flex-1 gap-1.5" : "w-full gap-3.5")}>
            <div className="flex flex-col gap-1.5">
              <div className={cn("flex justify-between gap-2", open && "sr-only")}>
                <label htmlFor={nameId} className={LABEL}>
                  {t("nameLabel")}
                </label>
                {remaining <= COUNTDOWN_FROM && (
                  <span className="text-xs text-muted-foreground tabular-nums">
                    <span aria-hidden>{remaining}</span>
                    <span className="sr-only">{t("charactersLeft", { count: remaining })}</span>
                  </span>
                )}
              </div>
              <Input
                id={nameId}
                autoFocus={props.focusName}
                value={state.name}
                maxLength={NAME_LIMIT}
                readOnly={locked}
                enterKeyHint="done"
                placeholder={t("namePlaceholder")}
                onChange={(e) => dispatch({ type: "setName", value: e.target.value })}
                onKeyDown={keepOnEnter}
                className={cn(
                  "h-12 rounded-xl px-3.5 text-base md:text-base",
                  // While the words are typed, the name reads as the page's heading.
                  open && "group-has-[textarea:focus]:h-8 group-has-[textarea:focus]:border-transparent group-has-[textarea:focus]:px-0 group-has-[textarea:focus]:text-2xl",
                )}
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <span id={whenId} className={cn(LABEL, open && "sr-only")}>
                {t("whenLabel")}
              </span>
              <div className="flex flex-wrap items-center gap-2.5">
                <Button
                  type="button"
                  variant="outline"
                  disabled={locked}
                  aria-labelledby={`${whenId} ${dateId}`}
                  onClick={() => setPicker(({ key }) => ({ open: true, key: key + 1 }))}
                  className="h-11 rounded-full px-4 font-semibold"
                >
                  <Calendar className="size-4" aria-hidden />
                  <span id={dateId} className="first-letter:uppercase">
                    {when}
                  </span>
                </Button>
                {state.seededFromPhoto && <span className="text-sm text-muted-foreground">{t("fromPhoto")}</span>}
              </div>
            </div>
          </div>
        </div>

        <div className="flex flex-col gap-1.5">
          <label htmlFor={wordsId} className={cn(LABEL, open && "group-has-[textarea:focus]:sr-only")}>
            {t("wordsLabel")}
          </label>
          <textarea
            id={wordsId}
            value={state.description}
            readOnly={locked}
            rows={3}
            placeholder={t("wordsPlaceholder")}
            onChange={(e) => dispatch({ type: "setDescription", value: e.target.value })}
            className="field-sizing-content w-full shrink-0 scroll-mb-32 resize-none rounded-xl border border-input bg-transparent px-3.5 py-3 text-base outline-none placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
          />
        </div>

        {!open && (
          <Button
            type="button"
            variant="ghost"
            disabled={!ready}
            onClick={() => props.onKeep("complete")}
            className="mt-auto h-11 shrink-0 self-center rounded-full px-4 text-muted-foreground"
          >
            {t("makePebbleNow")}
          </Button>
        )}
      </div>

      <div className={cn("-mx-4 mt-auto", !open && "bg-surface pb-[var(--safe-area-bottom)]")}>
        <KeepBar
          controls={controls}
          momentId={null}
          verb="keep"
          blocked={!canKeep(state, false)}
          note={note}
          busy={locked}
          onPress={() => props.onKeep("save")}
        />
      </div>

      <DatePickerDialog
        key={picker.key}
        open={picker.open}
        onOpenChange={(next) => setPicker((current) => ({ ...current, open: next }))}
        initialDate={date}
        onSave={(next) => {
          // Closing on the same date is no edit: a later photo may still date it.
          if (next.getTime() !== date.getTime()) dispatch({ type: "setHappenedAt", value: next.toISOString() })
        }}
      />
    </>
  )
}
