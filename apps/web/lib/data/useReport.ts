"use client"

import { useCallback } from "react"
import type { ReportReason, ReportTarget } from "@/lib/data/content-report"
import { useDataProvider } from "@/lib/data/provider-context"

/** Files a report. Filing the same thing twice succeeds: the first report stands. */
export function useReport() {
  const { provider } = useDataProvider()

  const report = useCallback(
    async (target: ReportTarget, reason: ReportReason, detail: string): Promise<void> => {
      if (!provider) throw new Error("Not authenticated")
      await provider.report(target, reason, detail)
    },
    [provider],
  )

  return { report, ready: provider !== null }
}
