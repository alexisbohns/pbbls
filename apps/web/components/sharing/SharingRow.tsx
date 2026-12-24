"use client"

import { ChevronRight } from "lucide-react"
import { useTranslations } from "next-intl"
import { AUDIENCE_ICONS } from "@/components/sharing/audience"
import { useSharingSummary } from "@/components/sharing/useSharingSummary"
import { useConnections } from "@/lib/data/useConnections"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import type { MomentSharing } from "@/lib/types"
import { cn } from "@/lib/utils"

type SharingRowProps = {
  sharing: MomentSharing
  onOpen: () => void
}

/** Who can see the moment, on one line that opens the sharing sheet. */
export function SharingRow({ sharing, onOpen }: SharingRowProps) {
  const t = useTranslations("sharing")
  const summary = useSharingSummary()
  // Only named people need their names.
  const { connections } = useConnections(sharing.level === "people")
  const Icon = AUDIENCE_ICONS[sharing.level]
  const label = summary(sharing, connections)

  return (
    <button
      type="button"
      onClick={onOpen}
      className="flex min-h-12 w-full items-center gap-3 rounded-xl bg-surface px-4 py-2 text-left text-sm font-medium text-foreground transition-colors outline-none hover:bg-muted/70 focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none"
    >
      <Icon className={cn(PBBLS_ICON_SIZE.inline, "shrink-0 text-muted-foreground")} />
      <span className="sr-only">{t("rowAria", { audience: label })}</span>
      <span aria-hidden className="min-w-0 flex-1 break-words">
        {label}
      </span>
      <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
    </button>
  )
}
