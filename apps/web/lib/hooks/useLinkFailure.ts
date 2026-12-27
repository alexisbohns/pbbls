"use client"

import { useTranslations } from "next-intl"
import { momentErrorKey } from "@/lib/data/moment-write-error"

/** What to say of a link that failed. Sending it again is safe: the last call wins. */
export function useLinkFailure() {
  const t = useTranslations("souls.link")
  const tErrors = useTranslations("moment.errors")
  const tConnections = useTranslations("connections")

  return (err: unknown): string => {
    const key = momentErrorKey(err)
    if (key === "connectionLinked") return tErrors(key)
    return key === "personGone" ? tConnections("detailNotFound") : t("failed")
  }
}
