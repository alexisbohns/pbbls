"use client"

import { useState } from "react"
import { FlagUnderline } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { ReportSheet } from "@/components/report/ReportSheet"
import { Button } from "@/components/ui/button"
import type { ReportTarget } from "@/lib/data/content-report"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"

type ReportButtonProps = {
  target: ReportTarget
  /** What the row shows, so a screen reader can tell one Report from another. */
  name: string
}

/** Report, on a row of a list (#840). */
export function ReportButton({ target, name }: ReportButtonProps) {
  const t = useTranslations("report")
  const [open, setOpen] = useState(false)

  return (
    <>
      <Button
        variant="ghost"
        size="icon"
        className="size-11 shrink-0 rounded-full text-muted-foreground"
        aria-label={t("actionNamed", { name })}
        onClick={() => setOpen(true)}
      >
        <FlagUnderline className={PBBLS_ICON_SIZE.row} />
      </Button>
      <ReportSheet target={target} open={open} onOpenChange={setOpen} />
    </>
  )
}
