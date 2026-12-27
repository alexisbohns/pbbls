"use client"

import { useCallback, useEffect, useReducer, useRef, useState } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import type { Moment } from "@/lib/types"
import { useAuth } from "@/lib/data/auth-context"
import { useMoment } from "@/lib/data/useMoment"
import { useMoments } from "@/lib/data/useMoments"
import { useSouls } from "@/lib/data/useSouls"
import { useCollections } from "@/lib/data/useCollections"
import { mergePeople } from "@/lib/data/moment-people"
import { completePebblePayload, type CompletePebblePayload } from "@/lib/data/moment-payloads"
import { momentDisplayName } from "@/lib/data/moment-row"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useCompleteAutosave } from "@/lib/hooks/useCompleteAutosave"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { draftFromSnapshot, type CompleteDraftSnapshot } from "@/lib/record/complete-draft-store"
import { closeSentence, type KeptFrom } from "@/lib/record/kept"
import { createPendingPeopleSaver } from "@/lib/record/pending-people"
import { initialSentenceState, SENTENCE_STEPS, sentenceReducer, type SentenceStep } from "@/lib/record/sentence"
import { sentenceDoor } from "@/lib/record/sentence-door"
import { PeopleFaces } from "@/components/moment/PeopleFaces"
import { PebbleNotFound } from "@/components/pebble/PebbleNotFound"
import { CompleteSuccessStep } from "@/components/record/complete/CompleteSuccessStep"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import { Sentence } from "@/components/record/sentence/Sentence"
import { cn } from "@/lib/utils"

type SentenceFlowProps = {
  /** The moment to complete, lowercased. */
  momentId: string
  /** Set when opened from the kept page: ✕ then returns there. */
  from: KeptFrom | null
}

type Completion = { karmaDelta: number; before: Moment; sent: CompletePebblePayload }

/**
 * Makes a moment the caller's pebble by completing a sentence (#1516, spec F17
 * to F23): four questions, then one `complete_pebble`, then the stone. Its
 * collection and who sees it are asked on the last screen.
 *
 * Who was there belongs to the moment (#1871), so it is not asked here. An
 * older draft's people are saved on the moment when restored.
 *
 * Orchestration only: the rules live in the pure reducer
 * (`lib/record/sentence.ts`), the questions in `Sentence`, the autosave in
 * `useCompleteAutosave`. ✕ never asks (PD-W6): the answers are already saved on
 * this device.
 */
export function SentenceFlow({ momentId, from }: SentenceFlowProps) {
  const t = useTranslations("record.flow")
  const tSentence = useTranslations("record.sentence")
  const tComplete = useTranslations("record.complete")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()

  const { user } = useAuth()
  const { moment, loading } = useMoment(momentId)
  const { completePebble, setMomentSouls } = useMoments()
  const { souls } = useSouls()
  const { collections } = useCollections()

  const [flow, dispatch] = useReducer(sentenceReducer, undefined, () => initialSentenceState())
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [completion, setCompletion] = useState<Completion | null>(null)

  const alreadyCompleted = !loading && moment?.pebble != null && completion === null && !submitting

  // A moment that already carries the caller's pebble has nothing to complete:
  // its answers are edited in Edit pebble.
  const completedMomentId = alreadyCompleted ? moment?.id : undefined
  useEffect(() => {
    if (completedMomentId) router.replace(`/pebble/${completedMomentId}/edit-pebble`)
  }, [completedMomentId, router])

  // ---------------------------------------------------------------------------
  // Autosave (PD-W7): restored once the store has loaded, never after success.
  // ---------------------------------------------------------------------------

  const handleRestore = useCallback(
    (snapshot: CompleteDraftSnapshot) => {
      const draft = draftFromSnapshot(snapshot, {
        soulIds: new Set(souls.map((s) => s.id)),
        collectionIds: new Set(collections.map((c) => c.id)),
      })
      dispatch({ type: "hydrate", draft })
    },
    [souls, collections],
  )

  const {
    flush: flushAutosave,
    clear: clearAutosave,
    forgetPendingPeople,
  } = useCompleteAutosave({
    ownerId: user?.id ?? null,
    momentId,
    draft: flow.draft,
    ready: !loading && moment !== undefined && moment.pebble === null && completion === null,
    onRestore: handleRestore,
  })

  // ---------------------------------------------------------------------------
  // An older draft's people: the moment's now, saved before the pebble is made
  // ---------------------------------------------------------------------------

  const [peopleSaver] = useState(createPendingPeopleSaver)
  const { pendingSoulIds } = flow.draft
  const writePendingPeople = async () => {
    await setMomentSouls(momentId, mergePeople(moment?.soul_ids ?? [], pendingSoulIds))
    // Here and not after a dispatch: the flow may be closed by now.
    forgetPendingPeople(momentId)
  }

  useEffect(() => {
    if (!moment || moment.pebble || pendingSoulIds.length === 0) return
    peopleSaver
      .saveOnRestore(writePendingPeople)
      ?.then(() => dispatch({ type: "peopleSaved" }))
      // They stay in the draft: `handleSubmit` tries again.
      .catch((err: unknown) => console.warn("[sentence-flow] saving the draft's people failed", err))
  })

  // ---------------------------------------------------------------------------
  // Leaving
  // ---------------------------------------------------------------------------

  const exitToPath = useCallback(() => {
    router.push(`/path?focus=${momentId}`)
  }, [router, momentId])

  const goTo = useCallback(
    (step: SentenceStep) => {
      // Back out of the success screen leaves the flow: the pebble exists.
      if (completion) {
        exitToPath()
        return
      }
      dispatch({ type: "goTo", step })
    },
    [completion, exitToPath],
  )
  const closeList = useCallback(() => dispatch({ type: "closeList" }), [])
  const { goBack, pushed } = useRecordFlowHistory(`sentence:${momentId}`, SENTENCE_STEPS, flow.step, goTo, {
    locked: flow.list !== null || submitting,
    onHeldBack: closeList,
  })

  // Taken on arrival, so a sentence left by the browser's Back leaves no marker.
  const byDoorRef = useRef(false)
  useEffect(() => {
    if (sentenceDoor.take(momentId)) byDoorRef.current = true
  }, [momentId])

  // A second press before the page has moved would go back twice as far.
  const closingRef = useRef(false)
  const handleClose = useCallback(() => {
    if (closingRef.current) return
    closingRef.current = true
    flushAutosave()
    const exit = closeSentence(momentId, from, { byDoor: byDoorRef.current, pushed: pushed() })
    if ("go" in exit) window.history.go(exit.go)
    else if ("replace" in exit) router.replace(exit.replace)
    else router.push(exit.push)
  }, [flushAutosave, router, from, momentId, pushed])

  const handleBack = (by: "button" | "swipe") => {
    if (flow.step !== "duration") goBack()
    // The first question has none before it: only its button leaves.
    else if (by === "button") handleClose()
  }

  // ---------------------------------------------------------------------------
  // Completing
  // ---------------------------------------------------------------------------

  // Two presses in the same tick come before the button locks: one runs.
  const submittingRef = useRef(false)
  const handleSubmit = async () => {
    if (submittingRef.current || !moment) return
    const payload = completePebblePayload(momentId, flow.draft)
    if (!payload) return
    submittingRef.current = true
    setSubmitting(true)
    const before = moment
    try {
      // First: a first completion takes the people the moment holds.
      if (pendingSoulIds.length > 0) {
        await peopleSaver.saveBeforeCompleting(writePendingPeople)
        dispatch({ type: "peopleSaved" })
      }
      let karmaDelta = 0
      await completePebble(payload, {
        reason: "pebble_created",
        // The success screen shows the amount, so the pill would be redundant.
        onKarmaEarned: (delta) => {
          karmaDelta = delta
        },
      })
      clearAutosave()
      setSubmitError(null)
      setCompletion({ karmaDelta, before, sent: payload })
      dispatch({ type: "completed" })
    } catch (err) {
      // The sentence stays put with its answers and its autosave. If only the
      // answer was lost, the next press updates the pebble that was made.
      console.error("[sentence-flow] completing failed", err)
      setSubmitError(tErrors(momentErrorKey(err)))
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  // ---------------------------------------------------------------------------
  // Render
  // ---------------------------------------------------------------------------

  if (loading || alreadyCompleted) {
    return <p className="py-12 text-center text-sm text-muted-foreground">{t("loading")}</p>
  }

  if (!moment && !completion) {
    return <PebbleNotFound description={tErrors("momentNotFound")} />
  }

  if (completion) {
    return (
      <section
        aria-label={tComplete("aria")}
        className="mx-auto flex min-h-[calc(100dvh-4rem-var(--safe-area-top)-var(--safe-area-bottom))] w-full max-w-lg flex-col"
      >
        <CompleteSuccessStep
          moment={moment}
          before={completion.before}
          sent={completion.sent}
          karmaDelta={completion.karmaDelta}
          onExit={exitToPath}
        />
      </section>
    )
  }

  const people = mergePeople(moment?.soul_ids ?? [], pendingSoulIds)
  return (
    <section aria-label={tComplete("aria")} className={cn(MOMENT_SCREEN, MOMENT_SCREEN_PINNED)}>
      <Sentence
        state={flow}
        dispatch={dispatch}
        withPeople={people.length > 0}
        name={momentDisplayName(moment?.name ?? null)}
        faces={<PeopleFaces soulIds={people} />}
        onBack={handleBack}
        onClose={handleClose}
        end={{ label: tSentence("seeMyPebble"), busy: submitting, error: submitError, onPress: () => void handleSubmit() }}
      />
    </section>
  )
}
