"use client"

import type { ReactNode } from "react"
import { useTranslations } from "next-intl"
import { DomainGlyph } from "@/components/record/DomainGlyph"
import { DOMAIN_PICKED, DOMAIN_PICKED_SIGN } from "@/components/record/sentence/domain-ink"
import { SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { SentenceHeader } from "@/components/record/sentence/SentenceHeader"
import type { SentenceWords } from "@/components/record/sentence/useSentenceWords"
import { useListOpening } from "@/components/record/sentence/useListOpening"
import { Button } from "@/components/ui/button"
import type { DomainRow } from "@/lib/data/useDomains"
import { MAX_DOMAINS } from "@/lib/record/sentence"
import { domainGroups, otherDomains } from "@/lib/record/sentence-choices"
import { cn } from "@/lib/utils"

type DomainListProps = {
  /** The sentence as it stands. */
  heading: ReactNode
  rows: readonly DomainRow[]
  withPeople: boolean
  picked: readonly string[]
  words: SentenceWords
  onToggle: (id: string) => void
  onValidate: () => void
  onClose: () => void
}

/** Every domain with its description, in four groups (spec F20). */
export function DomainList({ heading, rows, withPeople, picked, words, onToggle, onValidate, onClose }: DomainListProps) {
  const t = useTranslations("record.sentence")
  const { headingRef, bodyRef } = useListOpening()
  const full = picked.length >= MAX_DOMAINS

  const groups = [
    ...domainGroups(withPeople).map(({ key, slugs }): { key: string; title: string; members: DomainRow[] } => ({
      key,
      title: t(`group.${key}`),
      members: slugs.flatMap((slug) => rows.find((row) => row.slug === slug) ?? []),
    })),
    { key: "other", title: t("otherGroup"), members: otherDomains(rows, words.domainName, words.locale) },
  ].filter((group) => group.members.length > 0)

  return (
    <div
      className="flex min-h-0 flex-1 flex-col"
      onKeyDown={(event) => {
        if (event.key === "Escape") onClose()
      }}
    >
      <SentenceHeader onBack={onClose}>
        <h2 ref={headingRef} tabIndex={-1} className="font-medium outline-none">
          {heading}
        </h2>
      </SentenceHeader>
      <div ref={bodyRef} className="-mx-1 mt-2 flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto overscroll-contain px-1 pt-6 pb-6">
        {groups.map(({ key, title, members }) => (
          <section key={key} aria-labelledby={`group-${key}`} className="flex flex-col gap-2">
            <h3 id={`group-${key}`} className="font-heading text-xl font-semibold">
              {title}
            </h3>
            <ul className="flex flex-col gap-1.5">
              {members.map((row) => {
                const pressed = picked.includes(row.id)
                const idle = full && !pressed
                return (
                  <li key={row.id}>
                    <button
                      type="button"
                      aria-pressed={pressed}
                      aria-disabled={idle || undefined}
                      onClick={idle ? undefined : () => onToggle(row.id)}
                      className={cn(
                        "flex min-h-15 w-full scroll-mb-24 cursor-pointer items-center gap-4 rounded-2xl px-4 py-2 text-left outline-none focus-visible:ring-2 focus-visible:ring-ring aria-disabled:cursor-default aria-disabled:opacity-40",
                        pressed ? DOMAIN_PICKED : "bg-surface text-foreground",
                      )}
                    >
                      {row.glyph && (
                        <DomainGlyph
                          strokes={row.glyph.strokes}
                          viewBox={row.glyph.viewBox}
                          className="size-6 shrink-0"
                          strokeClassName={pressed ? DOMAIN_PICKED_SIGN : "text-primary"}
                        />
                      )}
                      <span className="flex min-w-0 flex-col break-words hyphens-auto">
                        <span className="font-semibold">{words.domainName(row)}</span>
                        <span className={cn("text-[0.8125rem]", !pressed && "text-muted-foreground")}>{words.domainLabel(row)}</span>
                      </span>
                    </button>
                  </li>
                )
              })}
            </ul>
          </section>
        ))}
      </div>
      <SentenceBar ruled>
        <Button disabled={picked.length === 0} onClick={onValidate} className={cn(SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON)}>
          {t("validate")}
        </Button>
      </SentenceBar>
    </div>
  )
}
