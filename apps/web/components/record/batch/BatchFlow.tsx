"use client"

import { useCallback, useEffect, useRef, useState } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { BatchBoard } from "@/components/record/batch/BatchBoard"
import { BatchNaming } from "@/components/record/batch/BatchNaming"
import { BatchSummary } from "@/components/record/batch/BatchSummary"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import { useBatch } from "@/lib/data/useBatch"
import { useBatchPhotos } from "@/lib/hooks/useBatchPhotos"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { useWarnBeforeUnload } from "@/lib/hooks/useWarnBeforeUnload"
import { batchDoneHref } from "@/lib/record/batch"
import { backFrom } from "@/lib/record/batch-run"
import { cn } from "@/lib/utils"
import { inAppLinkHref } from "@/lib/utils/in-app-link"
import { withTimeout } from "@/lib/utils/with-timeout"

/** One entry for the whole batch: its pages are phases, and Back is always asked. */
const BATCH_STEPS = ["batch"] as const
const stay = () => {}

/** The Path opens on a moment only if the store has it: this long at most is waited for it. */
const READ_MS = 3000

type BatchFlowProps = {
  files: readonly File[]
  /** Back from the board, before anything is kept: the start page. */
  onBack: () => void
}

/**
 * Several photos at once (#1516, F6): the board, naming, the summary. Every
 * moment is its owner's alone. Back never shows a page left behind: it goes to
 * the start page, asks while photos upload, sums up while naming, or leaves.
 * Rules live in `lib/record/batch-run.ts`.
 */
export function BatchFlow({ files, onBack }: BatchFlowProps) {
  const t = useTranslations("record.batch")
  const tKept = useTranslations("record.kept")
  const router = useRouter()
  const { batch, view } = useBatch(files, () => toast.error(tKept("changesUnchecked")))
  const previews = useBatchPhotos(batch)
  /** Where the person is going, while the dialog asks. */
  const [leaveTo, setLeaveTo] = useState<string | null>(null)
  const [leaving, setLeaving] = useState(false)
  useWarnBeforeUnload(view.uploading || view.savingTexts)

  const mountedRef = useRef(true)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  // The browser's Back is read here, and answered with what the page knows then.
  const backRef = useRef(stay)
  const askOnBack = useCallback(() => backRef.current(), [])
  const { depart } = useRecordFlowHistory("batch", BATCH_STEPS, "batch", stay, {
    guard: { hold: true, onAsk: askOnBack },
  })

  // A second press before the page has moved would go back twice as far.
  const leavingRef = useRef(false)
  const go = async (href: string) => {
    if (leavingRef.current) return
    leavingRef.current = true
    setLeaving(true)
    setLeaveTo(null)
    await withTimeout(batch.leave(), READ_MS, "reload after a batch").catch((err: unknown) =>
      console.warn("[record] leaving before the store was read", err),
    )
    // Replaced, so Back never returns to a finished batch.
    if (mountedRef.current) depart(() => router.replace(href), { replace: true })
  }

  /** Asks while photos upload, whatever the way out. */
  const leaveFor = (href: string) => {
    if (batch.view().uploading) setLeaveTo(href)
    else void go(href)
  }

  const back = () => {
    if (leavingRef.current) return
    switch (backFrom(batch.view())) {
      case "start":
        // Through `depart`: a Back of the browser's is undone first.
        depart(onBack)
        return
      case "summary":
        batch.finishLater()
        return
      case "ask":
      case "leave":
        leaveFor(batchDoneHref(batch.view().items))
    }
  }
  useEffect(() => {
    backRef.current = back
  })

  // The sidebar's links are outside this page, and would drop the photos still
  // to go. A link to this same page leaves nothing.
  const linkRef = useRef<(event: MouseEvent) => void>(stay)
  useEffect(() => {
    linkRef.current = (event) => {
      const href = inAppLinkHref(event)
      if (!href || !batch.view().uploading) return
      if (new URL(href, location.href).pathname === location.pathname) return
      event.preventDefault()
      if (!leavingRef.current) leaveFor(href)
    }
  })
  useEffect(() => {
    const onClick = (event: MouseEvent) => linkRef.current(event)
    document.addEventListener("click", onClick, true)
    return () => document.removeEventListener("click", onClick, true)
  }, [])

  // The other page's focused element is gone: its heading takes over, with no
  // keyboard. The board keeps its button while the photos go.
  const sectionRef = useRef<HTMLElement>(null)
  const page = view.phase === "keeping" ? "board" : view.phase
  useEffect(() => {
    sectionRef.current?.querySelector("h1")?.focus({ preventScroll: true })
    sectionRef.current?.scrollIntoView({ block: "start" })
  }, [page])

  const { naming } = view
  const named = naming && view.items.find((item) => item.snapId === naming.snapIds[naming.at])

  return (
    <>
      <section
        ref={sectionRef}
        aria-label={t("aria")}
        className={cn(MOMENT_SCREEN, "scroll-mt-[calc(2rem+var(--safe-area-top))]", page === "naming" ? MOMENT_SCREEN_PINNED : "min-[375px]:px-1")}
      >
        {page === "board" && <BatchBoard view={view} previews={previews} onKeep={batch.keepAll} onBack={back} />}
        {naming && named && (
          <BatchNaming
            item={named}
            at={naming.at}
            count={naming.snapIds.length}
            preview={previews[named.snapId]}
            draft={view.draft}
            onEdit={batch.edit}
            onNext={batch.next}
            onSkip={batch.skip}
            onFinishLater={batch.finishLater}
          />
        )}
        {page === "summary" && (
          <BatchSummary
            view={view}
            previews={previews}
            leaving={leaving}
            onRetry={() => {
              // A question left from the first run is not this one's.
              setLeaveTo(null)
              batch.retry()
            }}
            onNameOthers={batch.nameOthers}
            onOpen={(momentId) => leaveFor(`/pebble/${momentId}`)}
            onDone={back}
          />
        )}
      </section>

      {/* Nothing to ask once the last photo is in. */}
      <AlertDialog open={leaveTo !== null && view.uploading} onOpenChange={(open) => !open && setLeaveTo(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t("leaveTitle")}</AlertDialogTitle>
            <AlertDialogDescription>{t("leaveDetail")}</AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t("stay")}</AlertDialogCancel>
            <Button variant="destructive" onClick={() => leaveTo && void go(leaveTo)}>
              {t("leave")}
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
