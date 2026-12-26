"use client"

import { KarmaDot } from "@pbbls/icons"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import Link from "next/link"
import { cn } from "@/lib/utils"
import { useTranslations } from "next-intl"
import type { CompleteDraft } from "@/lib/data/moment-payloads"
import { momentDisplayName } from "@/lib/data/moment-row"
import { successStone } from "@/lib/record/complete"
import type { Moment } from "@/lib/types"
import { Button } from "@/components/ui/button"
import { OpenedStone } from "@/components/pebble/stone/OpenedStone"

type CompleteSuccessStepProps = {
  /** The moment as the store holds it now, after the reload. */
  moment: Moment | undefined
  /** The moment as it was when the write went out: the fallback if the reload failed. */
  before: Moment
  draft: CompleteDraft
  karmaDelta: number
  /** A lowlight at full intensity: no karma line, a calm sentence and a way to support instead. */
  quiet: boolean
  onExit: () => void
}

/**
 * The pebble, drawn on (R12): the stone with its derived glyph (a bare stone
 * when none), the moment's name or "Untitled", and what it earned. The karma
 * pill is suppressed on this path (`onKarmaEarned`): the amount is on screen.
 */
export function CompleteSuccessStep({
  moment,
  before,
  draft,
  karmaDelta,
  quiet,
  onExit,
}: CompleteSuccessStepProps) {
  const t = useTranslations("record.flow.success")
  const tComplete = useTranslations("record.complete")
  const tMoment = useTranslations("moment")

  const { pebble, reloaded } = successStone(moment, before, draft)
  const named = (moment ?? before).name
  const name = momentDisplayName(named)
  // The server still granted the karma; this screen just does not announce it.
  const karma = reloaded && !quiet ? karmaDelta : 0

  return (
    <div className="flex min-h-0 flex-1 flex-col items-center justify-center gap-8 py-8">
      <OpenedStone moment={{ name: named, pebble }} displayed={224} />

      <div className="flex flex-col items-center gap-2 text-center">
        {name ? (
          // User-authored, so never localized.
          <h2 className="font-heading text-xl font-semibold text-balance">{name}</h2>
        ) : (
          <h2 className="font-heading text-xl font-semibold italic text-muted-foreground">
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

      <Button onClick={onExit} className="w-full">
        {t("exit")}
      </Button>
    </div>
  )
}
