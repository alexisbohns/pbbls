"use client"

import { useCallback, useEffect, useMemo, useReducer, useRef, useState } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import type { Moment } from "@/lib/types"
import { useAuth } from "@/lib/data/auth-context"
import { useMoment } from "@/lib/data/useMoment"
import { useMoments } from "@/lib/data/useMoments"
import { useSharingChoice } from "@/lib/data/useSharingChoice"
import { useSouls } from "@/lib/data/useSouls"
import { useCollections } from "@/lib/data/useCollections"
import { mergePeople } from "@/lib/data/moment-people"
import { completeDraftOf, completePebblePayload, sentenceDraftOf } from "@/lib/data/moment-payloads"
import { momentErrorKey, shareFailureOf } from "@/lib/data/moment-write-error"
import { useCompleteAutosave } from "@/lib/hooks/useCompleteAutosave"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { draftFromSnapshot, type CompleteDraftSnapshot } from "@/lib/record/complete-draft-store"
import {
  completeFlowReducer,
  initialCompleteState,
  isDraftComplete,
  optionalButtonIsSkip,
  quietSuccess,
} from "@/lib/record/complete"
import { closeSentence, type KeptFrom } from "@/lib/record/kept"
import { createPendingPeopleSaver } from "@/lib/record/pending-people"
import { sentenceDoor } from "@/lib/record/sentence-door"
import { COMPLETE_COUNTED_STEPS, COMPLETE_STEPS, type CompleteStep } from "@/lib/record/steps"
import { prewarmValenceArt } from "@/lib/valence/stone-art"
import { PebbleNotFound } from "@/components/pebble/PebbleNotFound"
import { RecordFlowChrome } from "@/components/record/flow/RecordFlowChrome"
import {
  RecordStepScaffold,
  type RecordStepAction,
} from "@/components/record/flow/RecordStepScaffold"
import { SharingFailedDialog } from "@/components/sharing/SharingFailedDialog"
import { CompleteStepContent } from "./CompleteStepContent"
import { CompleteSuccessStep } from "./CompleteSuccessStep"
import { useCompleteStepCopy } from "./complete-step-copy"

type CompleteFlowProps = {
  /** The moment to complete, lowercased. */
  momentId: string
  /** Set when opened from the kept page: ✕ then returns there. */
  from: KeptFrom | null
}

type Completion = { karmaDelta: number; before: Moment }

/**
 * The Complete flow (#1050): valence · emotion · domain · collection ·
 * privacy → success, turning a moment into the caller's pebble through one
 * `complete_pebble` write. Ported from iOS `CompleteFlowView`. The choice of
 * who sees it is a second write, `set_moment_audience`, after the pebble: a
 * failure leaves the moment seen by no one new, and is offered again.
 *
 * Who was there belongs to the moment (#1871), so it is not asked here. An
 * older draft's people are saved on the moment when restored.
 *
 * Orchestration only — gating, back, Skip / Done and resume live in the pure
 * reducer (`lib/record/complete.ts`), the autosave in `useCompleteAutosave`.
 * ✕ never asks (PD-W6): the answers are already saved on this device.
 */
export function CompleteFlow({ momentId, from }: CompleteFlowProps) {
  const t = useTranslations("record.flow")
  const tComplete = useTranslations("record.complete")
  const tErrors = useTranslations("moment.errors")
  const tSharing = useTranslations("sharing")
  const router = useRouter()

  const { user } = useAuth()
  const { moment, loading } = useMoment(momentId)
  const { completePebble, setMomentSouls } = useMoments()
  const { souls } = useSouls()
  const { collections } = useCollections()

  const [flow, dispatch] = useReducer(completeFlowReducer, undefined, () => initialCompleteState())
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [completion, setCompletion] = useState<Completion | null>(null)
  const [shareFailure, setShareFailure] = useState<"idle" | "failed" | "retrying">("idle")
  /** The pebble may be shared: the dialog must not say nothing changed. */
  const [shareUnchecked, setShareUnchecked] = useState(false)
  const sharing = useSharingChoice(moment)

  const alreadyCompleted = !loading && moment?.pebble != null && completion === null && !submitting

  // A moment that already carries the caller's pebble has nothing to complete:
  // its answers are edited in Edit pebble.
  const completedMomentId = alreadyCompleted ? moment?.id : undefined
  useEffect(() => {
    if (completedMomentId) router.replace(`/pebble/${completedMomentId}/edit-pebble`)
  }, [completedMomentId, router])

  // The valence fan wobbles nine artworks on first sight.
  useEffect(() => prewarmValenceArt(), [])

  // ---------------------------------------------------------------------------
  // Autosave (PD-W7): restored once the store has loaded, never after success.
  // ---------------------------------------------------------------------------

  const handleRestore = useCallback(
    (snapshot: CompleteDraftSnapshot) => {
      const draft = draftFromSnapshot(snapshot, {
        soulIds: new Set(souls.map((s) => s.id)),
        collectionIds: new Set(collections.map((c) => c.id)),
      })
      // This flow holds one domain (R13).
      dispatch({ type: "hydrate", draft: completeDraftOf({ ...draft, domainIds: draft.domainIds.slice(0, 1) }) })
    },
    [souls, collections],
  )

  const sentenceDraft = useMemo(() => sentenceDraftOf(flow.draft), [flow.draft])
  const {
    flush: flushAutosave,
    clear: clearAutosave,
    forgetPendingPeople,
  } = useCompleteAutosave({
    ownerId: user?.id ?? null,
    momentId,
    draft: sentenceDraft,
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
      .catch((err: unknown) => console.warn("[complete-flow] saving the draft's people failed", err))
  })

  // ---------------------------------------------------------------------------
  // Leaving
  // ---------------------------------------------------------------------------

  const exitToPath = useCallback(() => {
    router.push(`/path?focus=${momentId}`)
  }, [router, momentId])

  const goTo = useCallback(
    (step: CompleteStep) => {
      // Back out of the success screen leaves the flow: the pebble exists, and
      // the privacy step again would offer a second write.
      if (completion) {
        exitToPath()
        return
      }
      dispatch({ type: "goTo", step })
    },
    [completion, exitToPath],
  )
  const { goBack, pushed } = useRecordFlowHistory(COMPLETE_STEPS, flow.step, goTo)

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

  // ---------------------------------------------------------------------------
  // Completing
  // ---------------------------------------------------------------------------

  const canSubmit = isDraftComplete(flow.draft) && sharing.complete
  const { save: saveSharing, changed: sharingChanged } = sharing

  const shareMoment = async () => {
    try {
      await saveSharing(momentId)
      setShareFailure("idle")
    } catch (err) {
      console.error("[complete-flow] set_moment_audience failed", err)
      // Kept across retries: a later failure does not prove the first write was lost.
      setShareUnchecked((unchecked) => unchecked || shareFailureOf(err) === "unconfirmed")
      setShareFailure("failed")
    }
  }

  const handleRetryShare = () => {
    setShareFailure("retrying")
    void shareMoment()
  }

  const handleSubmit = async () => {
    if (submitting || !moment) return
    const payload = completePebblePayload(momentId, sentenceDraft)
    if (!payload) return
    setSubmitting(true)
    setSubmitError(null)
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
      if (sharingChanged) await shareMoment()
      setCompletion({ karmaDelta, before })
      dispatch({ type: "completed" })
    } catch (err) {
      // The flow stays put with its answers and its autosave.
      console.error("[complete-flow] completing failed", err)
      setSubmitError(tErrors(momentErrorKey(err)))
    } finally {
      setSubmitting(false)
    }
  }

  // ---------------------------------------------------------------------------
  // Render
  // ---------------------------------------------------------------------------

  const copy = useCompleteStepCopy(flow.step)

  const actionFor = (): RecordStepAction | undefined => {
    switch (flow.step) {
      case "emotion":
      case "domain":
      case "success":
        return undefined
      case "valence":
        return {
          kind: "primary",
          label: t("continue"),
          enabled: true,
          onPress: () => dispatch({ type: "advance" }),
        }
      case "collection":
        return {
          kind: "text",
          label: optionalButtonIsSkip(flow) ? t("skip") : t("done"),
          onPress: () => dispatch({ type: "advance" }),
        }
      case "privacy":
        return {
          kind: "primary",
          label: tComplete("submit"),
          enabled: canSubmit,
          loading: submitting,
          onPress: () => void handleSubmit(),
        }
    }
  }

  if (loading || alreadyCompleted) {
    return <p className="py-12 text-center text-sm text-muted-foreground">{t("loading")}</p>
  }

  if (!moment && !completion) {
    return <PebbleNotFound description={tErrors("momentNotFound")} />
  }

  return (
    <section
      aria-label={tComplete("aria")}
      className="mx-auto flex min-h-[calc(100dvh-4rem-var(--safe-area-top)-var(--safe-area-bottom))] w-full max-w-lg flex-col gap-4"
    >
      {flow.step !== "success" && (
        <RecordFlowChrome
          steps={COMPLETE_STEPS}
          counted={COMPLETE_COUNTED_STEPS}
          step={flow.step}
          onBack={goBack}
          onClose={handleClose}
        />
      )}

      {flow.step === "success" && completion ? (
        <CompleteSuccessStep
          moment={moment}
          before={completion.before}
          draft={flow.draft}
          karmaDelta={completion.karmaDelta}
          quiet={quietSuccess(flow.draft)}
          onExit={exitToPath}
        />
      ) : (
        <RecordStepScaffold title={copy.title} subtitle={copy.subtitle} action={actionFor()}>
          <CompleteStepContent
            state={flow}
            sharing={sharing}
            submitting={submitting}
            submitError={submitError}
            onSelectValence={(intensity, positiveness) =>
              dispatch({ type: "selectValence", intensity, positiveness })
            }
            onSelectEmotion={(id) => dispatch({ type: "selectEmotion", id })}
            onSelectDomain={(id) => dispatch({ type: "selectDomain", id })}
            onSelectCollection={(id) => dispatch({ type: "selectCollection", id })}
          />
        </RecordStepScaffold>
      )}

      <SharingFailedDialog
        open={shareFailure !== "idle"}
        title={tSharing(shareUnchecked ? "title" : "failedTitle")}
        message={tSharing(shareUnchecked ? "keptUnchecked" : "failedMessage")}
        retrying={shareFailure === "retrying"}
        onRetry={handleRetryShare}
        onSkip={() => setShareFailure("idle")}
      />
    </section>
  )
}
