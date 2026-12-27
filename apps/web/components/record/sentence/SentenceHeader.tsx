"use client"

import type { ReactNode } from "react"
import { ChevronLeft, X } from "lucide-react"
import { useTranslations } from "next-intl"
import { cn } from "@/lib/utils"

type SentenceHeaderProps = {
  onBack: () => void
  /** Absent where back already leaves. */
  onClose?: () => void
  children: ReactNode
}

/** In px: large text needs the width between them. */
const BUTTON =
  "inline-flex size-[44px] cursor-pointer items-center justify-center rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring"

/** The sentence's top bar: back, what is being written, and ✕ where leaving would take several presses. */
export function SentenceHeader({ onBack, onClose, children }: SentenceHeaderProps) {
  const t = useTranslations("record.flow")
  return (
    <header className="grid shrink-0 grid-cols-[44px_minmax(0,1fr)_44px] items-start gap-2 min-[375px]:-mx-1">
      <button
        type="button"
        onClick={onBack}
        aria-label={t("back")}
        className={cn(BUTTON, "bg-m3-surface-container-lowest text-foreground shadow-md ring-1 ring-foreground/5 hover:bg-muted dark:bg-card dark:hover:bg-muted")}
      >
        <ChevronLeft className="size-[20px]" aria-hidden />
      </button>
      <div className="flex min-h-[44px] flex-col items-center justify-center text-center">{children}</div>
      {onClose && (
        <button
          type="button"
          onClick={onClose}
          aria-label={t("close")}
          className={cn(BUTTON, "text-muted-foreground hover:bg-muted hover:text-foreground")}
        >
          <X className="size-[20px]" aria-hidden />
        </button>
      )}
    </header>
  )
}
