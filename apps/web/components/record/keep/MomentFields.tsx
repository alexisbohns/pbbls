"use client"

import { useId, useState, type KeyboardEvent, type ReactNode } from "react"
import { useLocale, useTranslations } from "next-intl"
import { Calendar } from "lucide-react"
import { DatePickerDialog } from "@/components/record/DatePickerDialog"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { useRevealFocusedField } from "@/lib/hooks/useRevealFocusedField"
import type { KeptFieldsDraft } from "@/lib/record/kept"
import { NAME_LIMIT } from "@/lib/record/name"
import { cn } from "@/lib/utils"

type MomentFieldsProps = {
  draft: KeptFieldsDraft
  /** The photo, small beside the name over an on-screen keyboard. */
  photo: (frame: { small: boolean; heightClass: string }) => ReactNode
  /** The date on screen is the photo's. */
  seededFromPhoto?: boolean
  locked: boolean
  focusName?: boolean
  onEdit: (change: Partial<Pick<KeptFieldsDraft, "name" | "description">>) => void
  /** Another date than the one on screen, as an ISO string. */
  onPickDate: (happenedAt: string) => void
  /** The keyboard's OK in the name. */
  onNameEnter: (field: HTMLInputElement) => void
  onLeaveField?: () => void
  /** Scrolls with the fields, above them. */
  notice?: ReactNode
  /** Scrolls with the fields, under them. */
  children?: ReactNode
}

/** The counter stays out of the way until the end is in sight. */
const COUNTDOWN_FROM = 15
/** What the rest of the page leaves of the screen, between 120 and 220 px. */
const PHOTO_HEIGHT = "h-[clamp(7.5rem,calc(100dvh-40rem-var(--safe-area-top)-var(--safe-area-bottom)),13.75rem)]"
const LABEL = "text-xs font-semibold text-muted-foreground"

/** Photo, name, when, a few words: the scrolling part of the moment page (F3) and of the camera's kept page (F5). */
export function MomentFields(props: MomentFieldsProps) {
  const { draft, locked, onEdit } = props
  const t = useTranslations("record.capture")
  const locale = useLocale()
  const { open, inset } = useKeyboardOpen()
  useRevealFocusedField(open)
  const nameId = useId()
  const wordsId = useId()
  const whenId = useId()
  const dateId = useId()
  // The picker reads its date when mounted: a new key for each opening.
  const [picker, setPicker] = useState({ open: false, key: 0 })

  const date = new Date(draft.happenedAt)
  const when = new Intl.DateTimeFormat(locale, {
    weekday: "short",
    day: "numeric",
    month: "short",
    year: date.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date)
  const remaining = NAME_LIMIT - draft.name.length

  const submitOnEnter = (event: KeyboardEvent<HTMLInputElement>) => {
    // Enter that confirms an IME composition is not a submit; Safari reports it as keyCode 229.
    if (event.key !== "Enter" || event.nativeEvent.isComposing || event.keyCode === 229) return
    event.preventDefault()
    props.onNameEnter(event.currentTarget)
  }

  return (
    <>
      {/* The scrolling part, between the header and the bar. Its side and top room keeps focus rings whole. */}
      <div
        className="group relative -mx-4 -my-1 flex flex-1 flex-col gap-3.5 px-4 py-1 [@media(min-height:35rem)]:min-h-0 [@media(min-height:35rem)]:overflow-y-auto"
        // Room for the keyboard, so the last field can be scrolled above the line.
        style={open ? { paddingBottom: inset } : undefined}
      >
        {props.notice}
        <div className="flex flex-wrap items-center gap-3">
          {props.photo({ small: open, heightClass: PHOTO_HEIGHT })}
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
                value={draft.name}
                maxLength={NAME_LIMIT}
                readOnly={locked}
                enterKeyHint="done"
                placeholder={t("namePlaceholder")}
                onChange={(e) => onEdit({ name: e.target.value })}
                onKeyDown={submitOnEnter}
                onBlur={props.onLeaveField}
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
                {props.seededFromPhoto && <span className="text-sm text-muted-foreground">{t("fromPhoto")}</span>}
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
            value={draft.description}
            readOnly={locked}
            rows={3}
            placeholder={t("wordsPlaceholder")}
            onChange={(e) => onEdit({ description: e.target.value })}
            onBlur={props.onLeaveField}
            className="field-sizing-content w-full shrink-0 scroll-mb-32 resize-none rounded-xl border border-input bg-transparent px-3.5 py-3 text-base outline-none placeholder:text-muted-foreground focus-visible:border-ring focus-visible:ring-3 focus-visible:ring-ring/50"
          />
        </div>

        {props.children}
      </div>

      <DatePickerDialog
        key={picker.key}
        open={picker.open}
        onOpenChange={(next) => setPicker((current) => ({ ...current, open: next }))}
        initialDate={date}
        onSave={(next) => {
          // Closing on the same date is no edit: a later photo may still date it.
          if (next.getTime() !== date.getTime()) props.onPickDate(next.toISOString())
        }}
      />
    </>
  )
}
