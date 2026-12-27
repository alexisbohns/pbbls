"use client"

import { useEffect, useRef, useState } from "react"
import { Loader2 } from "lucide-react"
import { KarmaDot } from "@pbbls/icons"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import Link from "next/link"
import { cn } from "@/lib/utils"
import { useTranslations } from "next-intl"
import type { CompletePebblePayload } from "@/lib/data/moment-payloads"
import { isCompleted, momentDisplayName } from "@/lib/data/moment-row"
import { quietSuccess, successStone } from "@/lib/record/success"
import type { Moment } from "@/lib/types"
import { Button } from "@/components/ui/button"
import { OpenedStone } from "@/components/pebble/stone/OpenedStone"
import { SuccessRows } from "@/components/record/complete/SuccessRows"

/** The longest the way out waits for the collection: a failure after that is said in a toast. */
const HOLD_MS = 4000

type CompleteSuccessStepProps = {
  /** The moment as the store holds it now, after the reload. */
  moment: Moment | undefined
  /** The moment as it was when the write went out: the fallback if the reload failed. */
  before: Moment
  /** What `complete_pebble` was sent. */
  sent: CompletePebblePayload
  karmaDelta: number
  onExit: () => void
}

/**
 * The pebble, drawn on (R12): the stone with its derived glyph (a bare stone
 * when none), the moment's name or "Untitled", and what it earned. The karma
 * pill is suppressed on this path (`onKarmaEarned`): the amount is on screen.
 * The rows below need the pebble the store read back.
 */
export function CompleteSuccessStep({
  moment,
  before,
  sent,
  karmaDelta,
  onExit,
}: CompleteSuccessStepProps) {
  const t = useTranslations("record.flow.success")
  const tComplete = useTranslations("record.complete")
  const tMoment = useTranslations("moment")

  const { pebble, reloaded } = successStone(moment, before, sent)
  // A lowlight at full intensity: no karma line, a calm sentence and a way to support instead.
  const quiet = quietSuccess(sent)
  const named = (moment ?? before).name
  const name = momentDisplayName(named)
  // The server still granted the karma; this screen just does not announce it.
  const karma = reloaded && !quiet ? karmaDelta : 0

  const [saving, setSaving] = useState(false)
  const [waited, setWaited] = useState(false)
  useEffect(() => {
    if (!saving) return
    const timer = window.setTimeout(() => setWaited(true), HOLD_MS)
    return () => {
      window.clearTimeout(timer)
      setWaited(false)
    }
  }, [saving])
  const held = saving && !waited

  // The button that led here is gone.
  const headingRef = useRef<HTMLHeadingElement>(null)
  useEffect(() => headingRef.current?.focus({ preventScroll: true }), [])

  return (
    <div className="flex min-h-0 flex-1 flex-col items-center justify-center gap-8 py-8">
      <OpenedStone moment={{ name: named, pebble }} displayed={224} />

      <div className="flex flex-col items-center gap-2 text-center">
        {name ? (
          // User-authored, so never localized.
          <h2 ref={headingRef} tabIndex={-1} className="font-heading text-xl font-semibold text-balance outline-none">{name}</h2>
        ) : (
          <h2 ref={headingRef} tabIndex={-1} className="font-heading text-xl font-semibold italic text-muted-foreground outline-none">
            {tMoment("untitled")}
          </h2>
        )}
        {karma > 0 && (
          <p className="flex items-center gap-1.5 text-sm font-medium">
            <KarmaDot className={cn(PBBLS_ICON_SIZE.inline, "text-primary")} />
            <span aria-hidden>{t("karma", { count: karma })}</span>
            <span className="sr-only">{tComplete("karmaAria", { count: karma })}</span>
          </p>
        )}
        {quiet && (
          <>
            <p className="max-w-xs text-sm text-balance text-muted-foreground">{t("quiet")}</p>
            <Link
              href="/settings/support"
              className="text-sm font-medium text-primary underline underline-offset-4"
            >
              {t("getSupport")}
            </Link>
          </>
        )}
      </div>

      {moment && isCompleted(moment) && <SuccessRows moment={moment} sent={sent} quiet={quiet} saving={saving} onSaving={setSaving} />}

      <Button
        // Not `disabled`: that would drop the focus while it is held.
        aria-disabled={held || undefined}
        onClick={held ? undefined : onExit}
        className="h-auto min-h-13 w-full rounded-full py-2 text-base font-semibold whitespace-normal aria-disabled:cursor-default aria-disabled:opacity-60"
      >
        {held && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
        {t("exit")}
      </Button>
    </div>
  )
}
