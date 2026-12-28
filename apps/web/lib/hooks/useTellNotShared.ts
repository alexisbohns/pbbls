"use client"

import { useCallback } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import type { ShareFailure } from "@/lib/data/moment-write-error"

/**
 * For a share that failed with no page left to say so. Only a refusal proves it
 * stayed private, or, with `added`, that this one person was not added.
 */
export function useTellNotShared() {
  const t = useTranslations("sharing")
  return useCallback(
    (failure: ShareFailure, added?: string) => {
      const refused = added ? t("kept.added", { name: added }) : t("keptNotShared")
      if (failure === "refused") toast.error(t("failedTitle"), { description: refused })
      else toast.error(t("keptUnchecked"))
    },
    [t],
  )
}
