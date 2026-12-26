"use client"

import { useCallback, useEffect, useReducer, useRef, useState, type MouseEvent } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { MomentPage } from "@/components/record/keep/MomentPage"
import { StartPage } from "@/components/record/keep/StartPage"
import { SharingFailedDialog } from "@/components/sharing/SharingFailedDialog"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import { captureSavePayload } from "@/lib/data/moment-payloads"
import { momentErrorKey, type ShareFailure } from "@/lib/data/moment-write-error"
import { useMoments } from "@/lib/data/useMoments"
import { useSharingChoice } from "@/lib/data/useSharingChoice"
import { useCapturePhoto } from "@/lib/hooks/useCapturePhoto"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { useRetiredComposerDraftCleanup } from "@/lib/hooks/useRetiredComposerDraftCleanup"
import {
  KEEP_STEPS,
  afterKeepHref,
  afterLostAnswer,
  hasAnythingToKeep,
  initialKeepState,
  keepContent,
  keepMoment,
  keepReducer,
  pickPhoto,
  readyToKeep,
  removePhoto,
  shareAgain,
  unsavedNotice,
  type KeepStep,
} from "@/lib/record/keep-flow"
import { saveOnce } from "@/lib/record/keep-photo"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"
import { saveWords } from "@/lib/sharing/save-words"
import { cn } from "@/lib/utils"

type Saving = "save" | "complete" | null

/** Leaving by the browser's Back, which goes wherever it was going. */
const BACK = Symbol("back")

/** A kept moment whose sharing failed, and where it was leading. */
type Unshared = { id: string; href: string; then: "save" | "complete"; failure: ShareFailure }

/**
 * `/record` (#1516): the start page, then the moment page, kept with one
 * `save_moment` and then, when someone else is to see it, one
 * `set_moment_audience` (F12). `start` is where the flow opened: opened on the
 * moment page, it has no start page to go back to.
 *
 * The photo is the moment's once the save succeeds. A failed share leaves the
 * moment kept and private, and is retried alone. Leaving, by ✕, a link or the
 * browser's Back, asks only when there is something to keep, and Back is held
 * while a save runs, its failed share is asked about, or the page is on its way
 * out. Rules live in
 * `lib/record/keep-flow.ts`.
 */
export function KeepFlow({ start }: { start: KeepStep }) {
  const t = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tSharing = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()

  const { saveMoment, uploadSnap, findMomentBySnap, removeSnapFiles } = useMoments()

  const [state, dispatch] = useReducer(keepReducer, undefined, () => initialKeepState(new Date(), start))
  const [saving, setSaving] = useState<Saving>(null)
  const [saveError, setSaveError] = useState<string | null>(null)
  const [focusName, setFocusName] = useState(start === "moment")
  /** Where the person is going, while the close dialog asks. */
  const [leaveTo, setLeaveTo] = useState<string | typeof BACK | null>(null)
  const [unshared, setUnshared] = useState<Unshared | null>(null)
  const [retrying, setRetrying] = useState(false)
  // Once an answer is lost, no later refusal proves what was written.
  const lostSaveRef = useRef(false)
  const lostShareRef = useRef(false)
  // Two presses in the same tick come before the buttons lock: one runs.
  const [once] = useState(() => singleFlight((job: () => Promise<void>) => job()))

  const controls = useSharingChoice(undefined, keepContent(state))

  // A save outlives the page when the user leaves mid-flight: its resolution
  // must not then yank them off wherever they went.
  const mountedRef = useRef(true)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  useRetiredComposerDraftCleanup()

  // The other page's focused element is gone: its heading takes over, with no
  // keyboard and no scroll. Not on arrival, nor where the name is focused.
  const sectionRef = useRef<HTMLElement>(null)
  const shownStepRef = useRef(state.step)
  useEffect(() => {
    if (shownStepRef.current === state.step) return
    shownStepRef.current = state.step
    if (state.step === "moment" && focusName) return
    sectionRef.current?.querySelector("h1")?.focus({ preventScroll: true })
  }, [state.step, focusName])

  const photo = useCapturePhoto({
    uploadSnap,
    findMomentBySnap,
    removeSnapFiles,
    onPhoto: dispatch,
    onCaptureDate: (value) => dispatch({ type: "applyCaptureDate", value }),
    locked: saving !== null,
  })

  const goTo = useCallback((step: KeepStep) => dispatch({ type: "goTo", step }), [])
  const askOnBack = useCallback(() => setLeaveTo(BACK), [])
  const {
    goBack,
    leave: leaveByBack,
    depart,
  } = useRecordFlowHistory(KEEP_STEPS, state.step, goTo, {
    locked: saving !== null,
    guard: { hold: hasAnythingToKeep(state), onAsk: askOnBack },
  })

  const clearAnswer = () => controls.answerPhoto(null)

  const leave = (href: string, then: "save" | "complete") => {
    // Replaced, so Back never returns to an already kept moment.
    const replace = then === "complete"
    depart(() => (replace ? router.replace(href) : router.push(href)), { replace })
  }

  /** For a share that failed with no page left to say so. Only a refusal proves it stayed private. */
  const tellNotShared = (failure: ShareFailure) => {
    if (failure === "refused") toast.error(tSharing("failedTitle"), { description: tSharing("keptNotShared") })
    else toast.error(tSharing("keptUnchecked"))
  }

  const keep = (then: "save" | "complete", to: string | null = null) =>
    void once(async () => {
      if (!readyToKeep(state, controls.choice, saving !== null)) return
      // The save is followed, locked and spinning, on the moment page.
      if (state.step === "start") goTo("moment")
      setSaving(then)
      setSaveError(null)
      let kept: { id: string; failure: ShareFailure | null }
      try {
        kept = await keepMoment({
          save: () =>
            saveOnce(
              { saveMoment, findMomentBySnap },
              captureSavePayload({
                name: state.name,
                description: state.description,
                happenedAt: state.happenedAt,
                snap: state.snap,
              }),
            ),
          commit: photo.commit,
          share: controls.sharing.level === "secret" ? undefined : controls.save,
        })
      } catch (err) {
        // The upload stays for the retry, and the error lives on the moment page.
        console.error("[record] save_moment failed", err)
        const notice = unsavedNotice(err, lostSaveRef.current)
        lostSaveRef.current = notice === "unchecked"
        if (!mountedRef.current) {
          toast.error(t(notice))
          return
        }
        dispatch({ type: "goTo", step: "moment" })
        setSaveError(tErrors(momentErrorKey(err)))
        setSaving(null)
        return
      }
      lostShareRef.current = kept.failure === "unconfirmed"
      // `saving` stays set while the page leaves, so nothing can be pressed twice.
      if (!mountedRef.current) {
        if (kept.failure) tellNotShared(kept.failure)
        return
      }
      const href = afterKeepHref(kept.id, then, to)
      if (kept.failure) setUnshared({ id: kept.id, href, then, failure: kept.failure })
      else leave(href, then)
    })

  const retryShare = ({ id, href, then }: Omit<Unshared, "failure">) =>
    void once(async () => {
      setRetrying(true)
      const outcome = await shareAgain(controls.sharing.level, () => controls.save(id))
      if (outcome !== "shared" && outcome !== "onlyMe") {
        const failure = afterLostAnswer(lostShareRef.current, outcome)
        lostShareRef.current = failure === "unconfirmed"
        if (!mountedRef.current) {
          tellNotShared(failure)
          return
        }
        setUnshared({ id, href, then, failure })
        setRetrying(false)
        return
      }
      if (outcome === "onlyMe") toast(tSharing("staysWithYou"))
      if (mountedRef.current) leave(href, then)
    })

  /** ✕ and every link out: ask only when there is something to keep, never mid-save. */
  const leaveFor = (href: string) => {
    if (saving !== null) return
    if (hasAnythingToKeep(state)) setLeaveTo(href)
    else router.push(href)
  }

  // The faces row links to Connections when there is no one to pick.
  const askBeforeLink = (event: MouseEvent) => {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) return
    const link = event.target instanceof Element ? event.target.closest("a[href]") : null
    const href = link?.getAttribute("href")
    if (!href?.startsWith("/")) return
    event.preventDefault()
    leaveFor(href)
  }

  const close = () => leaveFor("/path")

  /** The only path that deletes the uploaded photo's files on purpose. */
  const discard = (to: string | typeof BACK) => {
    setLeaveTo(null)
    photo.discard()
    if (to === BACK) leaveByBack(() => depart(() => router.push("/path")))
    else depart(() => router.push(to))
  }

  // The close dialog's keep button names who will see it, as the bar does.
  const { level, connectionIds } = controls.choice
  const picked = level === "people" ? connectionIds : []
  const words = saveWords(controls.sharing, faceNames(picked, controls.people.connections, tSharing("someone")))

  return (
    <>
      <section
        ref={sectionRef}
        aria-label={t("aria")}
        onClickCapture={askBeforeLink}
        // Down to the bottom edge, past <main>'s padding, where the keep bar sits.
        className={cn(
          "relative mx-auto -mb-[calc(2rem+var(--safe-area-bottom))] flex min-h-[calc(100dvh-2rem-var(--safe-area-top))] w-full max-w-lg flex-col gap-3.5",
          // Exactly the screen's height, so the form scrolls and the bar stays.
          // Too short for both (landscape): the page flows.
          state.step === "moment" && "[@media(min-height:35rem)]:h-[calc(100dvh-2rem-var(--safe-area-top))]",
        )}
      >
        {state.step === "start" ? (
          <StartPage
            state={state}
            previewUrl={photo.previewUrl}
            onPick={(file) => {
              setFocusName(false)
              pickPhoto(saving !== null, file, { dispatch, pick: photo.pick, clearAnswer })
            }}
            onRetryPhoto={photo.retry}
            onRemovePhoto={() => removePhoto(saving !== null, { remove: photo.remove, clearAnswer })}
            onWrite={() => {
              setFocusName(state.photo === "none")
              goTo("moment")
            }}
            onClose={close}
          />
        ) : (
          <MomentPage
            state={state}
            previewUrl={photo.previewUrl}
            controls={controls}
            saving={saving}
            saveError={saveError}
            focusName={focusName}
            dispatch={dispatch}
            onRetryPhoto={photo.retry}
            onRemovePhoto={() => removePhoto(saving !== null, { remove: photo.remove, clearAnswer })}
            onKeep={(then) => keep(then)}
            onBack={start === "start" ? goBack : undefined}
            onClose={close}
          />
        )}
      </section>

      <AlertDialog open={leaveTo !== null} onOpenChange={(open) => !open && setLeaveTo(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{t("closeTitle")}</AlertDialogTitle>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>{t("keepGoing")}</AlertDialogCancel>
            <Button variant="destructive" onClick={() => leaveTo && discard(leaveTo)}>
              {tFlow("discard")}
            </Button>
            {readyToKeep(state, controls.choice, saving !== null) && (
              <Button
                onClick={() => {
                  setLeaveTo(null)
                  // ✕ and Back keep as the bar does; a link is still followed.
                  keep("save", leaveTo === BACK || leaveTo === "/path" ? null : leaveTo)
                }}
                className="h-auto min-h-8 whitespace-normal"
              >
                {tSharing(`keep.${words.key}`, "values" in words ? words.values : undefined)}
              </Button>
            )}
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <SharingFailedDialog
        open={unshared !== null}
        // Unchecked, it may be shared: the title must not say it could not be changed.
        title={tSharing(unshared?.failure === "unconfirmed" ? "title" : "failedTitle")}
        message={tSharing(unshared?.failure === "unconfirmed" ? "keptUnchecked" : "failedKeptMessage")}
        retrying={retrying}
        onRetry={() => unshared && retryShare(unshared)}
        onSkip={() => unshared && leave(unshared.href, unshared.then)}
      />
    </>
  )
}
