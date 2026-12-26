"use client"

import { ChevronLeft, X } from "lucide-react"
import { useTranslations } from "next-intl"

type KeepHeaderProps = {
  title: string
  /** Absent where there is no page to go back to. */
  onBack?: () => void
  onClose: () => void
  /** Keeps the chevron in place but inert, while a save is in flight. */
  backDisabled?: boolean
}

const BUTTON =
  "inline-flex size-11 cursor-pointer items-center justify-center rounded-full text-muted-foreground transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none disabled:pointer-events-none disabled:opacity-50"

/** The top bar of the two keep pages: back, the page's title, close. With no page behind, ✕ takes the back's place. */
export function KeepHeader({ title, onBack, onClose, backDisabled }: KeepHeaderProps) {
  const t = useTranslations("record.flow")
  const close = (
    <button type="button" onClick={onClose} aria-label={t("close")} className={BUTTON}>
      <X className="size-5" aria-hidden />
    </button>
  )

  return (
    <header className="-mx-2 flex items-center justify-between gap-2">
      {onBack ? (
        <button type="button" onClick={onBack} aria-label={t("back")} disabled={backDisabled} className={BUTTON}>
          <ChevronLeft className="size-5" aria-hidden />
        </button>
      ) : (
        close
      )}
      {/* Focusable so that it can take over when one page replaces the other. */}
      <h1 tabIndex={-1} className="text-lg font-semibold outline-none">
        {title}
      </h1>
      {onBack ? close : <span className="size-11" aria-hidden />}
    </header>
  )
}
