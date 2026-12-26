"use client"

import { useTranslations } from "next-intl"
import { RetryLine } from "@/components/record/kept/RetryLine"
import type { PendingWords } from "@/lib/record/pending-share"

type KeptNoticeProps = {
  words: PendingWords
  retrying: boolean
  onRetry: () => void
}

/** The moment is kept and its share failed: what is true, and Retry. */
export function KeptNotice({ words, retrying, onRetry }: KeptNoticeProps) {
  const t = useTranslations("sharing")
  const message =
    words.key === "unchecked" ? t("keptUnchecked") : t(`kept.${words.key}`, "values" in words ? words.values : undefined)

  return <RetryLine message={message} retrying={retrying} onRetry={onRetry} />
}
