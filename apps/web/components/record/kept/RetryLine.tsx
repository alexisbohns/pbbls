"use client"

import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { Button } from "@/components/ui/button"

type RetryLineProps = {
  message: string
  retrying: boolean
  onRetry: () => void
}

/** What failed on the kept page, and Retry. */
export function RetryLine({ message, retrying, onRetry }: RetryLineProps) {
  const t = useTranslations("common")
  return (
    <div role="alert" className="flex items-center gap-3 rounded-xl bg-destructive/10 py-2 pr-2 pl-4 text-destructive">
      <p className="min-w-0 flex-1 text-sm break-words">{message}</p>
      {/* Not `disabled`: that would drop the focus while it runs. */}
      <Button
        variant="ghost"
        aria-disabled={retrying || undefined}
        onClick={retrying ? undefined : onRetry}
        className="h-11 shrink-0 rounded-full px-3 font-semibold aria-disabled:cursor-default aria-disabled:opacity-60"
      >
        {retrying && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
        {t("retry")}
      </Button>
    </div>
  )
}
