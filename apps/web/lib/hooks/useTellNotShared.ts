"use client"

import { useCallback } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import type { ShareFailure } from "@/lib/data/moment-write-error"

/** For a share that failed with no page left to say so. Only a refusal proves it stayed private. */
export function useTellNotShared() {
  const t = useTranslations("sharing")
  return useCallback(
    (failure: ShareFailure) => {
      if (failure === "refused") toast.error(t("failedTitle"), { description: t("keptNotShared") })
      else toast.error(t("keptUnchecked"))
    },
    [t],
  )
}
