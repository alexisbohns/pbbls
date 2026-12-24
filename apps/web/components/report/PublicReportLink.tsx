"use client"

import { useState } from "react"
import Link from "next/link"
import { useTranslations } from "next-intl"
import { ReportSheet } from "@/components/report/ReportSheet"
import { useAuth } from "@/lib/data/auth-context"
import type { ReportTarget } from "@/lib/data/content-report"

type PublicReportLinkProps = {
  target: ReportTarget
  /** The page's own path, to come back to after signing in. */
  path: string
}

const STYLE =
  "inline-flex min-h-11 items-center rounded-md px-2 text-sm text-muted-foreground underline-offset-4 outline-none transition-colors hover:text-foreground hover:underline focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none"

/**
 * Report, on a page anyone can open (#840). A report has an author, so a
 * signed-out visitor goes through sign-in and comes back here.
 */
export function PublicReportLink({ target, path }: PublicReportLinkProps) {
  const t = useTranslations("report")
  const { isAuthenticated, isLoading } = useAuth()
  const [open, setOpen] = useState(false)

  // Held until the session is known, or a member would see "Sign in" flash.
  if (isLoading) return null

  if (!isAuthenticated) {
    return (
      <Link href={`/login?next=${encodeURIComponent(path)}`} className={STYLE}>
        {t("signInAction")}
      </Link>
    )
  }

  return (
    <>
      <button type="button" onClick={() => setOpen(true)} className={STYLE}>
        {t("action")}
      </button>
      <ReportSheet target={target} open={open} onOpenChange={setOpen} />
    </>
  )
}
