"use client"

import { ChevronRight } from "lucide-react"
import { People } from "@pbbls/icons"
import { useLocale, useTranslations } from "next-intl"
import { peopleNames } from "@/lib/data/moment-people"
import { useSouls } from "@/lib/data/useSouls"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import type { Moment } from "@/lib/types"
import { cn } from "@/lib/utils"

type PeopleRowProps = {
  moment: Moment
  onOpen: () => void
}

/** Who was there (#1871), on one line that opens the choice. It asks when nobody is noted. */
export function PeopleRow({ moment, onOpen }: PeopleRowProps) {
  const t = useTranslations("moment.people")
  const locale = useLocale()
  const { souls } = useSouls()
  const names = peopleNames(moment.soul_ids, souls, locale)

  return (
    <button
      type="button"
      onClick={onOpen}
      aria-label={names ? t("rowAria", { names }) : undefined}
      className="flex min-h-12 w-full items-center gap-3 rounded-xl bg-surface px-4 py-2 text-left text-sm font-medium text-foreground transition-colors outline-none hover:bg-muted/70 focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none"
    >
      <People className={cn(PBBLS_ICON_SIZE.inline, "shrink-0 text-muted-foreground")} />
      <span className="min-w-0 flex-1 break-words">{names ?? t("ask")}</span>
      <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
    </button>
  )
}
