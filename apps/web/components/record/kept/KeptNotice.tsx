"use client"

import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { Button } from "@/components/ui/button"
import type { PendingWords } from "@/lib/record/pending-share"

type KeptNoticeProps = {
  words: PendingWords
  retrying: boolean
  onRetry: () => void
}

/** The moment is kept and its share failed: what is true, and Retry. */
export function KeptNotice({ words, retrying, onRetry }: KeptNoticeProps) {
  const t = useTranslations("sharing")
  const tCommon = useTranslations("common")
  const message =
    words.key === "unchecked" ? t("keptUnchecked") : t(`kept.${words.key}`, "values" in words ? words.values : undefined)

  return (
    <div role="alert" className="flex items-center gap-3 rounded-xl bg-destructive/10 py-2 pr-2 pl-4 text-destructive">
      <p className="min-w-0 flex-1 text-sm break-words">{message}</p>
      <Button variant="ghost" disabled={retrying} onClick={onRetry} className="h-11 shrink-0 rounded-full px-3 font-semibold">
        {retrying && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
        {tCommon("retry")}
      </Button>
    </div>
  )
}
