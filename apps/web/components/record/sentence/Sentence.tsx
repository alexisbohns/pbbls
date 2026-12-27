"use client"

import { useEffect, useRef, useState, type Dispatch, type ReactNode } from "react"
import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { RetryLine } from "@/components/record/kept/RetryLine"
import { AnswerCells } from "@/components/record/sentence/AnswerCells"
import { DomainList } from "@/components/record/sentence/DomainList"
import { emotionInk, EMOTION_WORD } from "@/components/record/sentence/emotion-ink"
import { EmotionList } from "@/components/record/sentence/EmotionList"
import { DURATION_FIGURES, FigureCells, POLARITY_FIGURES } from "@/components/record/sentence/FigureCells"
import { SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON, SENTENCE_QUIET_BUTTON, SentenceBar } from "@/components/record/sentence/SentenceBar"
import { SentenceHeader } from "@/components/record/sentence/SentenceHeader"
import { SentenceLine, type SentenceAnswer } from "@/components/record/sentence/SentenceLine"
import { useSentenceWords } from "@/components/record/sentence/useSentenceWords"
import { Button } from "@/components/ui/button"
import { useDomains } from "@/lib/data/useDomains"
import { useEmotionsWithPalette } from "@/lib/data/useEmotionsWithPalette"
import { useSwipe } from "@/lib/hooks/useSwipe"
import {
  MAX_DOMAINS,
  SENTENCE_QUESTIONS,
  type SentenceAction,
  type SentenceQuestion,
  type SentenceState,
} from "@/lib/record/sentence"
import { shownCells, tenDomains, tenEmotions, type ShownCells } from "@/lib/record/sentence-choices"
import { previousIn, stepIndexIn } from "@/lib/record/steps"
import type { Intensity, Positiveness } from "@/lib/types"
import { cn } from "@/lib/utils"

const DURATIONS: readonly Intensity[] = [1, 2, 3]
const POLARITIES: readonly Positiveness[] = [-1, 0, 1]

/** One tap is one answer: a second one this soon after the screen changed is the same. */
const SETTLE_MS = 300

type SentenceProps = {
  state: SentenceState
  dispatch: Dispatch<SentenceAction>
  /** Someone is noted on the moment: the domains start with them (F19). */
  withPeople: boolean
  /** The moment's name; the header holds nothing without one. */
  name: string | null
  /** To the previous question, or out of the first: the caller's, whose history it is. */
  onBack: (by: "button" | "swipe") => void
  /** Leaves from any question. Without it there is no ✕. */
  onClose?: () => void
  /** The button after the last question. `error` stays shown until a press succeeds. */
  end: { label: string; busy: boolean; error: string | null; onPress: () => void }
}

function useShownCells(ten: readonly string[], picked: readonly string[]): readonly string[] {
  const [shown, setShown] = useState<ShownCells>(() => shownCells(null, ten, picked))
  const next = shownCells(shown, ten, picked)
  if (next !== shown) setShown(next)
  return next.cells
}

/** The rows of these slugs, in their order. A slug the database lacks leaves no cell. */
function rowsOf<T extends { slug: string }>(rows: readonly T[], slugs: readonly string[]): T[] {
  return slugs.flatMap((slug) => rows.find((row) => row.slug === slug) ?? [])
}

/**
 * The four questions of the sentence, one at a time (spec F17 to F22), and the
 * full list the last two open. Fills a flex column of the caller's. Holds no
 * answer: rules live in `lib/record/sentence.ts`. Nothing here shows the stone.
 */
export function Sentence({ state, dispatch, withPeople, name, onBack, onClose, end }: SentenceProps) {
  const t = useTranslations("record.sentence")
  const tFlow = useTranslations("record.flow")
  const tComplete = useTranslations("record.complete")
  const words = useSentenceWords()
  const emotions = useEmotionsWithPalette()
  const domains = useDomains()
  const { draft, list } = state
  const step: SentenceQuestion = state.step === "success" ? "domain" : state.step
  const previous = previousIn(SENTENCE_QUESTIONS, step)

  const intensity = draft.intensity ?? 1
  const positiveness = draft.positiveness ?? 0
  const emotion = emotions.rows.find((row) => row.id === draft.emotionId)
  const pickedDomains = draft.domainIds.flatMap((id) => domains.rows.find((row) => row.id === id) ?? [])
  const emotionCells = useShownCells(tenEmotions(intensity, positiveness), emotion ? [emotion.slug] : [])
  const domainCells = useShownCells(
    tenDomains(withPeople),
    pickedDomains.map((row) => row.slug),
  )

  const rootRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const allRef = useRef<HTMLButtonElement>(null)
  const seenRef = useRef<{ step: SentenceQuestion; list: SentenceState["list"] } | null>(null)
  const settledAtRef = useRef(0)

  // The question takes the focus, or "All" when its list closes.
  useEffect(() => {
    const seen = seenRef.current
    seenRef.current = { step, list }
    settledAtRef.current = Date.now() + SETTLE_MS
    if (list) return
    const target = seen?.list && seen.step === step ? allRef.current : headingRef.current
    target?.focus({ preventScroll: true })
    // Moves nothing where it is in sight: a page too short for a question may stand past it.
    target?.scrollIntoView({ block: "nearest" })
  }, [step, list])

  const press = (act: () => void) => {
    if (!end.busy && Date.now() >= settledAtRef.current) act()
  }
  const send = (action: SentenceAction) => press(() => dispatch(action))

  /** False only where the list would be empty. */
  const canOpenList = (step !== "emotion" || emotions.rows.length > 0) && (step !== "domain" || domains.rows.length > 0)
  const closeList = () => dispatch({ type: "closeList" })
  useSwipe(rootRef, (direction, target) => {
    // Over a list, only its header pulled down.
    if (list) {
      if (direction === "down" && target.closest("header")) closeList()
    } else if (direction === "up") {
      if (canOpenList) send({ type: "swipeUp" })
    } else press(() => onBack("swipe"))
  })

  // Which way the question comes in.
  const at = stepIndexIn(SENTENCE_QUESTIONS, step)
  const [came, setCame] = useState({ at, back: false })
  if (came.at !== at) setCame({ at, back: at < came.at })

  const answerOf = (question: SentenceQuestion): SentenceAnswer | null => {
    switch (question) {
      case "duration":
        return { text: t(`duration.${intensity}`), className: cn(draft.intensity === null && "text-muted-foreground") }
      case "polarity":
        return { text: t(`polarity.${positiveness}`), className: cn(draft.positiveness === null && "text-muted-foreground") }
      case "emotion":
        return emotion
          ? { text: words.emotionForm(emotion), className: cn("font-semibold", EMOTION_WORD), style: emotionInk(emotion) }
          : null
      case "domain":
        return pickedDomains.length > 0
          ? { text: words.domainsForm(pickedDomains), className: "font-semibold text-primary" }
          : null
    }
  }
  const stemOf = (question: SentenceQuestion): string => {
    if (question === "emotion" && draft.emotionId === null) return t("stemOpen.emotion")
    if (question === "domain" && draft.domainIds.length === 0) return t("stemOpen.domain")
    return t(`stem.${question}`)
  }

  // One element whatever it holds: the swipes listen on it.
  const screen = (content: ReactNode) => (
    <div ref={rootRef} className="flex min-h-0 flex-1 flex-col min-[375px]:px-1">
      {content}
    </div>
  )
  const listHeading = <SentenceLine stem={stemOf(step)} answer={answerOf(step)} className="text-[1.4375rem]" />
  if (list === "emotion") {
    return screen(
      <EmotionList
        heading={listHeading}
        question={<SentenceLine stem={stemOf(step)} answer={answerOf(step)} className="text-[2rem] font-medium" />}
        name={name}
        rows={emotions.rows}
        intensity={intensity}
        positiveness={positiveness}
        picked={draft.emotionId}
        words={words}
        onToggle={(id) => send({ type: "toggleEmotion", id })}
        onValidate={() => send({ type: "validate" })}
        onClose={closeList}
      />,
    )
  }
  if (list === "domain") {
    return screen(
      <DomainList
        heading={listHeading}
        rows={domains.rows}
        withPeople={withPeople}
        picked={draft.domainIds}
        words={words}
        onToggle={(id) => send({ type: "toggleDomain", id })}
        onValidate={() => send({ type: "validate" })}
        onClose={closeList}
      />,
    )
  }

  // One press for both: they fail together, offline.
  const loadAgain = () => {
    if (emotions.failed) emotions.retry()
    if (domains.failed) domains.retry()
  }
  /** The cells, or what stands in for them while there is nothing to choose from. */
  const choices = (question: "emotion" | "domain", source: { rows: readonly unknown[]; failed: boolean }, cells: ReactNode) => {
    if (source.rows.length > 0) return cells
    return (
      <div className="flex min-h-68 flex-col justify-center">
        {source.failed ? (
          <RetryLine message={t(`failed.${question}`)} retrying={false} onRetry={loadAgain} />
        ) : (
          <p className="text-center text-sm text-muted-foreground">{tFlow("loading")}</p>
        )}
      </div>
    )
  }

  const enter = "duration-300 animate-in fade-in motion-reduce:[--tw-enter-translate-y:0]"

  return screen(
    <>
      <SentenceHeader onBack={() => press(() => onBack("button"))} onClose={previous ? onClose : undefined}>
        <h1 className={cn("max-w-full truncate px-1 font-hand text-[1.375rem] font-semibold", !name && "sr-only")}>
          {name ?? tComplete("aria")}
        </h1>
      </SentenceHeader>

      {/* Equal shares above and below keep the question in the middle; the one above never overlaps it. */}
      <div key={step} className="flex flex-1 flex-col items-center gap-2 text-center">
        <div className="flex flex-1 flex-col items-center pt-1.5">
          {previous && (
            <button
              type="button"
              onClick={() => press(() => onBack("button"))}
              className={cn(
                enter,
                came.back ? "slide-in-from-top-4" : "slide-in-from-bottom-24",
                "min-h-11 cursor-pointer rounded-xl px-3 text-muted-foreground outline-none focus-visible:ring-2 focus-visible:ring-ring",
              )}
            >
              <span className="sr-only">{t("previous")}</span>
              <PastLine stem={stemOf(previous)} answer={answerOf(previous)} />
            </button>
          )}
        </div>
        <h2
          ref={headingRef}
          tabIndex={-1}
          className={cn(
            enter,
            came.back ? "slide-in-from-top-24" : "slide-in-from-bottom-16",
            "max-w-full scroll-my-4 font-medium outline-none",
          )}
        >
          <SentenceLine stem={stemOf(step)} answer={answerOf(step)} className="text-[2rem]" />
        </h2>
        <div className="flex-1 pb-2">
          {step === "domain" && draft.domainIds.length === 0 && <p className="text-foreground/80">{t("hint")}</p>}
        </div>
      </div>

      {step === "duration" || step === "polarity" ? (
        <div className="flex min-h-fit shrink flex-col justify-end pb-[calc(1.5rem+var(--safe-area-bottom))] [@media(min-height:35rem)]:basis-[24.375rem]">
          {step === "duration" ? (
            <FigureCells
              options={DURATIONS.map((value) => ({ value, label: t(`duration.${value}`) }))}
              figures={DURATION_FIGURES}
              picked={draft.intensity}
              onPick={(value) => send({ type: "pickDuration", value })}
            />
          ) : (
            <FigureCells
              options={POLARITIES.map((value) => ({ value, label: t(`polarity.${value}`) }))}
              figures={POLARITY_FIGURES}
              picked={draft.positiveness}
              onPick={(value) => send({ type: "pickPolarity", value })}
            />
          )}
        </div>
      ) : (
        <div className="flex min-h-0 flex-col">
          <span aria-hidden className="mx-auto mb-2 h-1 w-9.5 shrink-0 rounded-full bg-muted-foreground/30" />
          {/* The padding is the focus rings' room. */}
          <div className="-mx-1 min-h-24 overflow-y-auto overscroll-contain p-1">
            {step === "emotion"
              ? choices(
                  "emotion",
                  emotions,
                  <AnswerCells
                    words={words}
                    emotions={rowsOf(emotions.rows, emotionCells)}
                    picked={draft.emotionId ? [draft.emotionId] : []}
                    onToggle={(id) => send({ type: "toggleEmotion", id })}
                  />,
                )
              : choices(
                  "domain",
                  domains,
                  <AnswerCells
                    words={words}
                    domains={rowsOf(domains.rows, domainCells)}
                    full={draft.domainIds.length >= MAX_DOMAINS}
                    picked={draft.domainIds}
                    onToggle={(id) => send({ type: "toggleDomain", id })}
                  />,
                )}
          </div>
          {step === "domain" && end.error && (
            <div className="shrink-0 pt-2">
              <RetryLine message={end.error} retrying={end.busy} onRetry={() => press(end.onPress)} />
            </div>
          )}
          <SentenceBar>
            <Button
              ref={allRef}
              disabled={!canOpenList}
              onClick={() => send({ type: "openList" })}
              className={cn(SENTENCE_BUTTON, SENTENCE_QUIET_BUTTON, "min-w-[104px]")}
            >
              {t(`all.${step}`)}
            </Button>
            {step === "emotion" ? (
              <Button
                key="validate"
                disabled={draft.emotionId === null}
                onClick={() => send({ type: "validate" })}
                className={cn(SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON)}
              >
                {t("validate")}
              </Button>
            ) : (
              <Button
                key="end"
                disabled={draft.domainIds.length === 0 || draft.emotionId === null}
                // Not `disabled`: that would drop the focus while it runs.
                aria-disabled={end.busy || undefined}
                onClick={() => press(end.onPress)}
                className={cn(SENTENCE_BUTTON, SENTENCE_MAIN_BUTTON)}
              >
                {end.busy && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
                {end.label}
              </Button>
            )}
          </SentenceBar>
        </div>
      )}
    </>,
  )
}

/** The question answered, above: its answer stands out a little. */
function PastLine({ stem, answer }: { stem: string; answer: SentenceAnswer | null }) {
  return (
    <SentenceLine
      stem={stem}
      answer={answer && { ...answer, className: cn("font-semibold", answer.className) }}
      className="text-2xl font-medium"
    />
  )
}
