"use client"

import { useEffect, useRef, useState } from "react"
import { Loader2 } from "lucide-react"
import { Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { BATCH_GRID, BatchTile } from "@/components/record/batch/BatchTile"
import { useBatchWhen } from "@/components/record/batch/useBatchWhen"
import { SENTENCE_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { Button } from "@/components/ui/button"
import { momentDisplayName } from "@/lib/data/moment-row"
import type { BatchPreviews } from "@/lib/hooks/useBatchPhotos"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { batchCounts, type BatchView } from "@/lib/record/batch-run"
import { focusIfLost } from "@/lib/record/lost-focus"
import { cn } from "@/lib/utils"

type BatchSummaryProps = {
  view: BatchView
  previews: BatchPreviews
  /** Done was pressed, and the page is on its way out. */
  leaving: boolean
  onRetry: () => void
  onNameOthers: () => void
  onOpen: (momentId: string) => void
  onDone: () => void
}

/** What the batch became: the moments kept, what failed with Retry, and those still without a name. */
export function BatchSummary({ view, previews, leaving, onRetry, onNameOthers, onOpen, onDone }: BatchSummaryProps) {
  const t = useTranslations("record.batch")
  const tFlow = useTranslations("record.flow")
  const tCommon = useTranslations("common")
  const when = useBatchWhen()
  const { kept, failed, unnamed, unsaved } = batchCounts(view)
  const { retrying } = view
  const trouble = failed > 0 || unsaved > 0

  // The box goes with the last failure, and Retry's focus with it.
  const headingRef = useRef<HTMLHeadingElement>(null)
  const hadTrouble = useRef(trouble)
  useEffect(() => {
    if (hadTrouble.current && !trouble) focusIfLost(document, headingRef.current)
    hadTrouble.current = trouble
  }, [trouble])

  const [retried, setRetried] = useState(false)
  const retryStatus = retrying ? t("retrying") : trouble ? t("retryFailed") : t("retryDone")

  return (
    <>
      <header className="flex justify-end min-[375px]:-mx-1">
        <Button
          variant="ghost"
          aria-disabled={leaving || undefined}
          onClick={onDone}
          className="h-11 rounded-full bg-m3-surface-container-lowest px-4 text-[0.9375rem] font-semibold text-primary shadow-md ring-1 ring-foreground/5 hover:text-primary dark:bg-card"
        >
          {leaving && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
          {tFlow("done")}
        </Button>
      </header>

      <div className="flex flex-col gap-4 pt-3 pb-6">
        <div className="flex flex-col gap-3">
          <h1 ref={headingRef} tabIndex={-1} className="font-heading text-3xl font-semibold lining-nums outline-none">
            {t("keptTitle", { count: kept })}
          </h1>
          {kept > 0 && (
            <p className="flex items-center gap-3 text-[0.9375rem] leading-snug">
              <Lock className={cn(PBBLS_ICON_SIZE.row, "shrink-0 text-primary")} />
              {t("keptDetail")}
            </p>
          )}
        </div>

        <ul className={cn(BATCH_GRID, "gap-y-3")}>
          {view.items.map((item) => {
            const { momentId } = item
            const name = momentDisplayName(view.texts[item.snapId]?.name ?? "")
            const time = when.time(item.happenedAt)
            if (item.status !== "kept" || momentId === null) {
              return (
                <li key={item.snapId} className="flex flex-col gap-1">
                  <BatchTile src={previews[item.snapId]} faded>
                    {item.status === "keeping" && (
                      <span className="absolute inset-0 grid place-items-center">
                        <Loader2 className="size-5 animate-spin motion-reduce:animate-none" aria-hidden />
                      </span>
                    )}
                  </BatchTile>
                  <p className="font-mono text-xs leading-6 font-semibold text-destructive">{t("notSent")}</p>
                </li>
              )
            }
            return (
              <li key={item.snapId}>
                <button
                  type="button"
                  aria-label={t("open", { name: name ?? when.dayAndTime(item.happenedAt) })}
                  onClick={() => onOpen(momentId)}
                  className="flex w-full cursor-pointer flex-col gap-1 rounded-xl text-left outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2 focus-visible:ring-offset-background"
                >
                  <BatchTile src={previews[item.snapId]} />
                  {name ? (
                    <span className="max-w-full truncate pr-1 font-hand text-lg leading-6 font-semibold">{name}</span>
                  ) : (
                    <span className="font-mono text-xs leading-6">{time}</span>
                  )}
                </button>
              </li>
            )
          })}
        </ul>

        <p role="status" className="sr-only">
          {retried && retryStatus}
        </p>
        {trouble && (
          <div
            role="alert"
            className="flex items-center gap-3 rounded-xl bg-m3-error-container p-3.5 font-semibold text-m3-on-error-container"
          >
            <div className="min-w-0 flex-1 text-[0.9375rem] leading-snug">
              {failed > 0 && <p>{kept > 0 ? t("failed", { count: failed, kept }) : t("allFailed")}</p>}
              {unsaved > 0 && <p>{t("unsaved", { count: unsaved })}</p>}
            </div>
            <Button
              variant="ghost"
              // Not `disabled`: that would drop the focus while it runs.
              aria-disabled={retrying || undefined}
              onClick={() => {
                setRetried(true)
                onRetry()
              }}
              className="h-11 rounded-full bg-m3-surface-container-lowest px-4 text-[0.9375rem] font-semibold text-m3-error hover:text-m3-error aria-disabled:cursor-default aria-disabled:opacity-60"
            >
              {retrying && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
              {tCommon("retry")}
            </Button>
          </div>
        )}

        {unnamed > 0 && <p className="font-heading text-lg leading-snug lining-nums">{t("unnamed", { count: unnamed })}</p>}
      </div>

      {unnamed > 0 && (
        <SentenceBar ruled className="mt-auto bg-surface">
          <Button onClick={onNameOthers} className={cn(SENTENCE_BUTTON, "w-full")}>
            {t(unnamed === kept ? "nameAll" : "nameOthers", { count: unnamed })}
          </Button>
        </SentenceBar>
      )}
    </>
  )
}
