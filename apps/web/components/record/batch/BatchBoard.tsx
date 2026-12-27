"use client"

import { Loader2 } from "lucide-react"
import { Checkmark, Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { BATCH_GRID, BatchTile } from "@/components/record/batch/BatchTile"
import { useBatchWhen } from "@/components/record/batch/useBatchWhen"
import { SENTENCE_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { SentenceHeader } from "@/components/record/sentence/SentenceHeader"
import { Button } from "@/components/ui/button"
import type { BatchPreviews } from "@/lib/hooks/useBatchPhotos"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { announcedKept, byDay, type BatchItem } from "@/lib/record/batch"
import type { BatchView } from "@/lib/record/batch-run"
import { cn } from "@/lib/utils"

type BatchBoardProps = {
  view: BatchView
  previews: BatchPreviews
  onKeep: () => void
  onBack: () => void
}

/** The photos picked, by day, and one button that keeps them all for their owner. They stay in place while they go. */
export function BatchBoard({ view, previews, onKeep, onBack }: BatchBoardProps) {
  const t = useTranslations("record.batch")
  const when = useBatchWhen()
  const { items, dated } = view
  const keeping = view.phase === "keeping"
  const count = items.length
  const kept = items.filter((item) => item.status === "kept").length

  const grid = (of: readonly BatchItem[]) => (
    <ul className={cn(BATCH_GRID, "gap-y-3")}>
      {of.map((item) => (
        <li key={item.snapId} className="flex flex-col gap-1">
          <BatchTile src={previews[item.snapId]} faded={keeping && item.status !== "kept"}>
            {item.status === "keeping" && (
              <span className="absolute inset-0 grid place-items-center">
                <span className="rounded-full bg-background/80 p-1.5">
                  <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />
                </span>
              </span>
            )}
            {item.status === "kept" && (
              <span className="absolute right-1.5 bottom-1.5 rounded-full bg-background/90 p-1 text-foreground">
                <Checkmark className="size-4" />
              </span>
            )}
          </BatchTile>
          {/* Its line is there before the date is read. */}
          <p className="min-h-4 font-mono text-xs">{dated && (item.fromPhoto ? when.time(item.happenedAt) : t("now"))}</p>
        </li>
      ))}
    </ul>
  )

  return (
    <>
      <SentenceHeader onBack={onBack}>
        <h1 tabIndex={-1} className="font-heading text-lg font-semibold lining-nums outline-none">
          {t("count", { count })}
        </h1>
      </SentenceHeader>

      <div className="flex flex-col gap-3 pb-6">
        {view.left > 0 && <p className="text-sm text-muted-foreground">{t("leftOut", { left: view.left })}</p>}
        {dated
          ? byDay(items).map(({ day, items: of }) => (
              <section key={day} className="flex flex-col gap-2">
                <h2 className="text-xs font-semibold tracking-wider text-muted-foreground uppercase">
                  {when.day(of[0].happenedAt)}
                </h2>
                {grid(of)}
              </section>
            ))
          : grid(items)}
      </div>

      <SentenceBar ruled className="mt-auto flex-col gap-3 bg-surface">
        <p className="flex min-h-8 items-center gap-3 text-[0.9375rem]">
          <Lock className={cn(PBBLS_ICON_SIZE.row, "shrink-0 text-primary")} />
          {t("secretForNow")}
        </p>
        <Button
          // Not `disabled` while it runs: that would drop the focus.
          disabled={!dated}
          aria-disabled={keeping || undefined}
          onClick={keeping ? undefined : onKeep}
          className={cn(SENTENCE_BUTTON, "relative w-full tabular-nums aria-disabled:cursor-default aria-disabled:opacity-80")}
        >
          {!dated && (
            // Only when reading the dates lasts.
            <span className="absolute right-5 animate-in fade-in delay-500 fill-mode-both">
              <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />
            </span>
          )}
          {keeping ? t("progress", { kept, count }) : t("keepAll", { count })}
        </Button>
        <p role="status" className="sr-only">
          {keeping && t("progress", { kept: announcedKept(kept, count), count })}
        </p>
      </SentenceBar>
    </>
  )
}
