"use client"

import { useTranslations } from "next-intl"
import { sharedNames } from "@/lib/data/moment-sharing"
import type { Connection, MomentSharing } from "@/lib/types"

/** "Only you", "Léa and Tom", "My connections"… Until the names are known, "Some people". */
export function useSharingSummary() {
  const t = useTranslations("sharing")

  return (sharing: MomentSharing, connections: readonly Connection[]): string => {
    const [first, second, ...others] = sharedNames(sharing, connections, t("someone"))
    if (sharing.level !== "people" || !first) return t(`level.${sharing.level}`)
    if (!second) return first
    if (others.length === 0) return t("twoPeople", { first, second })
    return t("manyPeople", { first, second, count: others.length })
  }
}
