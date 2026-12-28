"use client"

import { useMemo, useRef, useState, type KeyboardEvent, type ReactNode } from "react"
import { flushSync } from "react-dom"
import { X } from "lucide-react"
import { MagnifyingMd } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { AnswerCells } from "@/components/record/sentence/AnswerCells"
import { emotionInk, EMOTION_LABEL, EMOTION_WORD } from "@/components/record/sentence/emotion-ink"
import { SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON, SENTENCE_QUIET_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { SentenceHeader } from "@/components/record/sentence/SentenceHeader"
import type { SentenceWords } from "@/components/record/sentence/useSentenceWords"
import { useListOpening } from "@/components/record/sentence/useListOpening"
import { Button } from "@/components/ui/button"
import type { EmotionWithPalette } from "@/lib/data/useEmotionsWithPalette"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { MAX_EMOTIONS } from "@/lib/record/sentence"
import { emotionSections, searchEmotions } from "@/lib/record/sentence-choices"
import type { Intensity, Positiveness } from "@/lib/types"
import { cn } from "@/lib/utils"

type EmotionListProps = {
  /** The sentence as it stands, for the header; and larger, over the search. */
  heading: ReactNode
  question: ReactNode
  name: string | null
  rows: readonly EmotionWithPalette[]
  intensity: Intensity
  positiveness: Positiveness
  picked: readonly string[]
  words: SentenceWords
  onToggle: (id: string) => void
  onValidate: () => void
  onClose: () => void
}

/** Every emotion, by family (spec F20), with the families as shortcuts and a search over the keyboard. */
export function EmotionList({ heading, question, name, rows, intensity, positiveness, picked, words, onToggle, onValidate, onClose }: EmotionListProps) {
  const t = useTranslations("record.sentence")
  const { headingRef, bodyRef } = useListOpening()
  const keyboard = useKeyboardOpen()
  const [query, setQuery] = useState<string | null>(null)
  const fieldRef = useRef<HTMLInputElement>(null)
  const searchRef = useRef<HTMLButtonElement>(null)
  const validateRef = useRef<HTMLButtonElement>(null)

  const { emotionName, locale } = words
  const sections = useMemo(
    () => emotionSections(rows, intensity, positiveness, emotionName, locale),
    // eslint-disable-next-line react-hooks/exhaustive-deps -- `emotionName` is new on every render and follows `locale`
    [rows, intensity, positiveness, locale],
  )
  const full = picked.length >= MAX_EMOTIONS

  const openSearch = () => {
    // In the press itself: a phone opens its keyboard for nothing else.
    flushSync(() => setQuery(""))
    fieldRef.current?.focus({ preventScroll: true })
  }
  const closeSearch = (next: "search" | "validate") => {
    flushSync(() => setQuery(null))
    const target = next === "validate" && !validateRef.current?.disabled ? validateRef.current : searchRef.current
    target?.focus({ preventScroll: true })
  }
  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key !== "Escape") return
    if (query === null) onClose()
    else closeSearch("search")
  }

  const goToFamily = (family: string) => {
    const target = bodyRef.current?.querySelector<HTMLElement>(`[data-family="${CSS.escape(family)}"]`)
    const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches
    target?.focus({ preventScroll: true })
    target?.scrollIntoView({ block: "start", behavior: still ? "auto" : "smooth" })
  }

  if (query !== null) {
    const results = query.trim() === "" ? [] : searchEmotions(sections, query, emotionName).flatMap((section) => section.rows)
    return (
      <div
        className="flex min-h-0 flex-1 flex-col"
        style={{ paddingBottom: keyboard.inset }}
        onKeyDown={onKeyDown}
        // On an iPhone, the field losing the focus drops the page before the click, which then misses its button.
        onMouseDown={(event) => {
          if (event.target instanceof Element && event.target.closest("button")) event.preventDefault()
        }}
      >
        <SentenceHeader onBack={() => closeSearch("search")}>
          {name && <p className="max-w-full truncate px-1 font-hand text-[1.375rem] font-semibold">{name}</p>}
        </SentenceHeader>
        <h2 className="my-auto py-3 text-center">{question}</h2>
        <div className="-mx-1 min-h-14 shrink-0 basis-auto overflow-y-auto overscroll-contain p-1 pb-3 [@media(min-height:35rem)]:shrink">
          <AnswerCells
            words={words}
            emotions={results}
            picked={picked}
            full={full}
            onToggle={(id) => {
              onToggle(id)
              closeSearch("validate")
            }}
          />
          <p role="status" className="text-center text-sm text-muted-foreground">
            {query.trim() !== "" && results.length === 0 && t("noMatch")}
          </p>
        </div>
        <SentenceBar
          ruled
          className={cn("bg-surface px-3 min-[375px]:px-3", keyboard.open && "py-2.5 [@media(min-height:40rem)]:pb-2.5")}
          inset={keyboard.inset}
        >
          <form
            role="search"
            onSubmit={(event) => {
              event.preventDefault()
              fieldRef.current?.blur()
            }}
            className="flex min-h-12 min-w-0 flex-1 items-center rounded-full bg-background pl-4 ring-2 ring-ring"
          >
            <MagnifyingMd className={cn(PBBLS_ICON_SIZE.row, "shrink-0 text-muted-foreground")} />
            <input
              ref={fieldRef}
              type="search"
              enterKeyHint="search"
              autoComplete="off"
              autoCorrect="off"
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              aria-label={t("search")}
              className="min-w-0 flex-1 appearance-none bg-transparent px-2.5 text-base outline-none [&::-webkit-search-cancel-button]:hidden"
            />
            <button
              type="button"
              aria-label={t(query === "" ? "closeSearch" : "clearSearch")}
              onClick={() => {
                if (query === "") return closeSearch("search")
                setQuery("")
                fieldRef.current?.focus({ preventScroll: true })
              }}
              className="grid size-12 shrink-0 cursor-pointer place-items-center rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring"
            >
              <X className="size-5" aria-hidden />
            </button>
          </form>
        </SentenceBar>
      </div>
    )
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col" onKeyDown={onKeyDown}>
      <SentenceHeader onBack={onClose}>
        <h2 ref={headingRef} tabIndex={-1} className="font-medium outline-none">
          {heading}
        </h2>
      </SentenceHeader>
      <nav aria-label={t("families")} className="-mx-4 shrink-0 overflow-x-auto border-b border-border pt-1 [scrollbar-width:none] min-[375px]:-mx-5">
        <ul className="flex w-max px-2 min-[375px]:px-3">
          {sections.map(({ family, rows: [first] }) => (
            <li key={family}>
              <button
                type="button"
                onClick={() => goToFamily(family)}
                style={emotionInk(first)}
                className={cn(
                  "min-h-11 cursor-pointer rounded-lg px-2.5 text-sm font-semibold outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-inset",
                  EMOTION_LABEL,
                )}
              >
                {words.familyName(first)}
              </button>
            </li>
          ))}
        </ul>
      </nav>
      <div ref={bodyRef} className="-mx-1 flex min-h-0 flex-1 flex-col gap-6 overflow-y-auto overscroll-contain px-1 pt-4 pb-6">
        {sections.map(({ family, rows: members }) => (
          <section key={family} aria-labelledby={`family-${family}`} className="flex flex-col gap-2">
            <h3
              id={`family-${family}`}
              data-family={family}
              tabIndex={-1}
              style={emotionInk(members[0])}
              className={cn("scroll-mt-4 font-heading text-xl font-semibold outline-none", EMOTION_WORD)}
            >
              {words.familyName(members[0])}
            </h3>
            <AnswerCells words={words} emotions={members} picked={picked} full={full} onToggle={onToggle} />
          </section>
        ))}
      </div>
      <SentenceBar ruled>
        <Button ref={searchRef} aria-label={t("search")} onClick={openSearch} className={cn(SENTENCE_BUTTON, SENTENCE_QUIET_BUTTON, "size-13 p-0")}>
          <MagnifyingMd className={PBBLS_ICON_SIZE.row} />
        </Button>
        <Button ref={validateRef} disabled={picked.length === 0} onClick={onValidate} className={cn(SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON)}>
          {t("validate")}
        </Button>
      </SentenceBar>
    </div>
  )
}
