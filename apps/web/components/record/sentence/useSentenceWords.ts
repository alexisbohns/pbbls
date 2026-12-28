"use client"

import { useLocale, useTranslations } from "next-intl"
import type { DomainRow } from "@/lib/data/useDomains"
import type { EmotionWithPalette } from "@/lib/data/useEmotionsWithPalette"

/**
 * The words of the sentence for reference rows, by slug: the short name in a
 * cell, the form in the sentence (spec F27). A slug this build has no form for
 * shows its name.
 */
export function useSentenceWords() {
  const locale = useLocale()
  // Untyped: slugs are DB values, not part of the typed message tree.
  const t = useTranslations() as unknown as { (key: string): string; has(key: string): boolean }
  const or = (key: string, fallback: string) => (t.has(key) ? t(key) : fallback)

  const emotionName = (row: EmotionWithPalette) => or(`emotion.${row.slug}.name`, row.name)
  const domainName = (row: DomainRow) => or(`domain.${row.slug}.name`, row.name)
  const emotionForm = (row: EmotionWithPalette) => or(`record.sentence.emotion.${row.slug}`, emotionName(row))
  const domainForm = (row: DomainRow) => or(`record.sentence.domain.${row.slug}`, domainName(row))
  const list = new Intl.ListFormat(locale, { type: "conjunction" })

  return {
    locale,
    emotionName,
    familyName: (row: EmotionWithPalette) => or(`emotionCategory.${row.category_slug}.name`, row.category_name),
    domainName,
    domainLabel: (row: DomainRow) => or(`domain.${row.slug}.label`, row.label),
    domainsForm: (rows: readonly DomainRow[]) => list.format(rows.map(domainForm)),
    /** The emotions' forms with the words between them, which have no row. */
    emotionsForm: (rows: readonly EmotionWithPalette[]): { text: string; row: EmotionWithPalette | null }[] => {
      let next = 0
      return list
        .formatToParts(rows.map(emotionForm))
        .map(({ type, value }) => ({ text: value, row: type === "element" ? rows[next++] : null }))
    },
  }
}

export type SentenceWords = ReturnType<typeof useSentenceWords>
