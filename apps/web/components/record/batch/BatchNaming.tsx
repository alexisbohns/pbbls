"use client"

import { useEffect, useId, useRef, useState, type CSSProperties, type KeyboardEvent, type MouseEvent } from "react"
import { Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { useBatchWhen } from "@/components/record/batch/useBatchWhen"
import { SENTENCE_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { Button } from "@/components/ui/button"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { useRevealFocusedField } from "@/lib/hooks/useRevealFocusedField"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import type { BatchItem } from "@/lib/record/batch"
import type { BatchText } from "@/lib/record/batch-run"
import { NAME_LIMIT } from "@/lib/record/name"
import { cn } from "@/lib/utils"

type BatchNamingProps = {
  item: BatchItem
  /** From 0, among `count`. */
  at: number
  count: number
  /** Null or absent: the photo is not drawn. */
  preview: string | null | undefined
  draft: BatchText
  onEdit: (change: Partial<BatchText>) => void
  onNext: () => void
  onSkip: () => void
  onFinishLater: () => void
}

const LABEL = "text-xs font-semibold tracking-wider text-muted-foreground uppercase"
const FIELD =
  "w-full rounded-xl bg-surface outline-none placeholder:text-muted-foreground focus-visible:ring-2 focus-visible:ring-ring"
const SHEET = "absolute inset-0 bg-m3-surface-container-lowest shadow-md dark:bg-card"

/** A phone would drop the keyboard, move the page, and miss the button. */
const keepFocus = (event: MouseEvent) => event.preventDefault()

/**
 * Naming the photos just kept, one at a time. The page stays mounted from photo
 * to photo, and the name has one field for all of them, in one place of the
 * document: over a keyboard, style alone lays it on the photo's card. Moving or
 * replacing it would close the keyboard.
 */
export function BatchNaming({ item, at, count, preview, draft, onEdit, onNext, onSkip, onFinishLater }: BatchNamingProps) {
  const t = useTranslations("record.batch")
  const tCapture = useTranslations("record.capture")
  const tSharing = useTranslations("sharing")
  const when = useBatchWhen()
  const { open, inset } = useKeyboardOpen()
  useRevealFocusedField(open)
  const [inWords, setInWords] = useState(false)
  const nameId = useId()
  const wordsId = useId()
  /** Over a keyboard, only what is being typed stays: the name, or the words. */
  const folded = open ? (inWords ? "words" : "name") : null

  // Another photo starts at the top, unless its words are typed next: over a
  // small screen's keyboard, they are lower than that.
  const bodyRef = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (document.activeElement instanceof HTMLTextAreaElement) return
    if (bodyRef.current) bodyRef.current.scrollTop = 0
  }, [at])

  /** A key held down would run through the photos, by the field or by a button. */
  const ignoreHeldEnter = (event: KeyboardEvent) => {
    if (event.key !== "Enter" || !event.repeat || event.target instanceof HTMLTextAreaElement) return
    event.preventDefault()
    event.stopPropagation()
  }

  const nextOnEnter = (event: KeyboardEvent<HTMLInputElement>) => {
    // Enter that confirms an IME composition is not a press; Safari reports it as keyCode 229.
    if (event.key !== "Enter" || event.nativeEvent.isComposing || event.keyCode === 229) return
    event.preventDefault()
    onNext()
  }

  const skip = (className: string) => (
    <Button
      variant="ghost"
      onMouseDown={keepFocus}
      onClick={onSkip}
      className={cn("rounded-full text-[1.0625rem] font-semibold text-primary hover:text-primary", className)}
    >
      {t("skip")}
    </Button>
  )

  return (
    <div
      onKeyDownCapture={ignoreHeldEnter}
      className="flex min-h-0 flex-1 flex-col min-[375px]:px-1"
      style={{ paddingBottom: inset, "--keyboard": `${inset}px` } as CSSProperties}
    >
      <header className="flex shrink-0 items-center justify-between gap-3 min-[375px]:-mx-1">
        <Button
          variant="ghost"
          onMouseDown={keepFocus}
          onClick={onFinishLater}
          className="h-11 rounded-full bg-m3-surface-container-lowest px-4 text-[0.9375rem] shadow-md ring-1 ring-foreground/5 dark:bg-card"
        >
          {t("finishLater")}
        </Button>
        <h1 tabIndex={-1} aria-live="polite" className="font-semibold tabular-nums outline-none">
          <span className="sr-only">{t("nameThem")} </span>
          {t("position", { at: at + 1, count })}
        </h1>
      </header>

      {/* Its side room keeps the sheets' corners and the focus rings whole. */}
      <div
        ref={bodyRef}
        className="-mx-4 flex flex-1 flex-col px-4 pt-3.5 pb-4 min-[375px]:-mx-5 min-[375px]:px-5 [@media(min-height:35rem)]:min-h-0 [@media(min-height:35rem)]:overflow-x-hidden [@media(min-height:35rem)]:overflow-y-auto"
      >
        <div className="relative shrink-0">
          <div className={cn("relative mx-auto w-[calc(100%-3.125rem)]", !folded && "mt-1.5 mb-6")}>
            {/* As many sheets under it as photos left, two at most. */}
            {!folded && at + 2 < count && <span aria-hidden className={cn(SHEET, "rotate-[2.2deg]")} />}
            {!folded && at + 1 < count && <span aria-hidden className={cn(SHEET, "-rotate-[2.2deg]")} />}
            <figure className="relative flex flex-col bg-m3-surface-container-lowest p-3.5 shadow-md dark:bg-card">
              <div
                className={cn(
                  "bg-muted",
                  folded === "name"
                    ? "h-[clamp(4rem,calc(100dvh-var(--keyboard)-19rem-var(--safe-area-top)),11.375rem)]"
                    : folded === "words"
                      ? "h-16"
                      : "h-[clamp(7.5rem,calc(100dvh-34rem-var(--safe-area-top)-var(--safe-area-bottom)),11.875rem)]",
                )}
              >
                {preview && (
                  // eslint-disable-next-line @next/next/no-img-element -- object URL
                  <img src={preview} alt={t("photoAlt")} className="size-full object-cover" />
                )}
              </div>
              {/* The field below reads it out, and lies here over a keyboard. */}
              <p aria-hidden className="mt-1.5 h-10 truncate font-hand text-[1.75rem] leading-10 font-semibold">
                {folded !== "name" && draft.name}
              </p>
              <figcaption className="h-5 truncate font-mono text-xs leading-5 text-muted-foreground first-letter:uppercase">
                {when.dayAndTime(item.happenedAt)}
              </figcaption>
            </figure>
          </div>

          <div className={cn(folded === "words" ? "sr-only" : folded === null && "flex flex-col gap-1.5")}>
            <label htmlFor={nameId} className={cn(LABEL, folded && "sr-only")}>
              {tCapture("nameLabel")}
            </label>
            <input
              id={nameId}
              value={draft.name}
              maxLength={NAME_LIMIT}
              enterKeyHint="next"
              autoComplete="off"
              placeholder={tCapture("namePlaceholder")}
              onFocus={() => setInWords(false)}
              onChange={(event) => onEdit({ name: event.target.value })}
              onKeyDown={nextOnEnter}
              className={cn(
                "font-hand text-[1.75rem] font-semibold placeholder:font-normal",
                folded === "name"
                  ? // Over the name's line on the card: its padding and the date are under it.
                    "absolute bottom-[calc(0.875rem+1.25rem)] left-[calc(1.5625rem+0.875rem)] h-10 w-[calc(100%-4.875rem)] bg-transparent caret-primary outline-none placeholder:text-muted-foreground"
                  : [FIELD, "h-14.5 px-3.5"],
              )}
            />
          </div>
        </div>

        <div className={cn("flex shrink-0 flex-col gap-1.5 pt-3", folded === "name" && "hidden")}>
          <label htmlFor={wordsId} className={LABEL}>
            {tCapture("wordsLabel")}
          </label>
          <textarea
            id={wordsId}
            value={draft.description}
            rows={1}
            placeholder={t("wordsPlaceholder")}
            onFocus={() => setInWords(true)}
            onChange={(event) => onEdit({ description: event.target.value })}
            className={cn(FIELD, "field-sizing-content min-h-14.5 resize-none px-3.5 py-2.5 text-base")}
          />
        </div>
      </div>

      <SentenceBar
        ruled
        inset={inset}
        className={cn(
          "bg-surface",
          open
            ? // Safari leaves a gap over the keyboard: the page must not show through.
              "flex-nowrap items-center py-2.5 after:absolute after:inset-x-0 after:top-full after:h-24 after:bg-surface [@media(min-height:40rem)]:pb-2.5"
            : "flex-col gap-3",
        )}
      >
        <p className={cn("flex min-h-8 items-center gap-3 text-[0.9375rem]", open && "min-w-0 flex-1")}>
          <Lock className={cn(PBBLS_ICON_SIZE.row, "shrink-0 text-primary")} />
          {open ? tSharing("level.secret") : t("alreadyKept")}
        </p>
        {folded === "words" ? (
          // Enter is a new line here: without Next, only Skip would be left, which drops the text.
          <Button onMouseDown={keepFocus} onClick={onNext} className={cn(SENTENCE_BUTTON, "shrink-0")}>
            {t("next")}
          </Button>
        ) : open ? (
          skip("h-13 shrink-0 px-3")
        ) : (
          <div className="flex gap-2.5">
            {skip("h-auto min-h-13 flex-1 px-3")}
            <Button onMouseDown={keepFocus} onClick={onNext} className={cn(SENTENCE_BUTTON, "flex-[1.7]")}>
              {t("next")}
            </Button>
          </div>
        )}
      </SentenceBar>
    </div>
  )
}
