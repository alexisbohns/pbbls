"use client"

import { useCallback, useEffect, useReducer, useRef, useState, type MouseEvent } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { BatchFlow } from "@/components/record/batch/BatchFlow"
import { MomentPage } from "@/components/record/keep/MomentPage"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import { StartPage } from "@/components/record/keep/StartPage"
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
import { useTellNotShared } from "@/lib/hooks/useTellNotShared"
import {
  KEEP_STEPS,
  afterKeepHref,
  hasAnythingToKeep,
  initialKeepState,
  keepContent,
  keepMoment,
  keepReducer,
  pickPhoto,
  readyToKeep,
  removePhoto,
  unsavedNotice,
  type KeepStep,
} from "@/lib/record/keep-flow"
import { saveOnce } from "@/lib/record/keep-photo"
import { pendingShares } from "@/lib/record/pending-share"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"
import { saveWords } from "@/lib/sharing/save-words"
import { cn } from "@/lib/utils"

/** Leaving by the browser's Back, which goes wherever it was going. */
const BACK = Symbol("back")

/**
 * `/record` (#1516): one moment, or the batch in its place once several photos
 * are picked. Back from the board is the start page again, with nothing on it.
 */
export function KeepFlow({ start }: { start: KeepStep }) {
  const [files, setFiles] = useState<readonly File[] | null>(null)
  const [cameBack, setCameBack] = useState(false)

  if (files) {
    return (
      <BatchFlow
        files={files}
        onBack={() => {
          setCameBack(true)
          setFiles(null)
        }}
      />
    )
  }
  return <OneMomentFlow start={start} cameBack={cameBack} onPickSeveral={setFiles} />
}

type OneMomentFlowProps = {
  start: KeepStep
  /** From the board: its focused element is gone. */
  cameBack: boolean
  onPickSeveral: (files: readonly File[]) => void
}

/**
 * The start page, then the moment page, kept with one
 * `save_moment` and then, when someone else is to see it, one
 * `set_moment_audience` (F12). `start` is where the flow opened: opened on the
 * moment page, it has no start page to go back to.
 *
 * The photo is the moment's once the save succeeds, and the flow gives its place
 * to the kept page, where a failed share is said and retried alone. Leaving, by
 * ✕, a link or the browser's Back, asks only when there is something to keep,
 * and Back is held while a save runs or the page is on its way out. Rules live
 * in `lib/record/keep-flow.ts`.
 */
function OneMomentFlow({ start, cameBack, onPickSeveral }: OneMomentFlowProps) {
  const t = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tSharing = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()

  const { saveMoment, uploadSnap, findMomentBySnap, removeSnapFiles } = useMoments()

  const [state, dispatch] = useReducer(keepReducer, undefined, () => initialKeepState(new Date(), start))
  const [saving, setSaving] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)
  const [focusName, setFocusName] = useState(start === "moment")
  /** Where the person is going, while the close dialog asks. */
  const [leaveTo, setLeaveTo] = useState<string | typeof BACK | null>(null)
  // Once an answer is lost, no later refusal proves what was written.
  const lostSaveRef = useRef(false)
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
  const shownStepRef = useRef(cameBack ? null : state.step)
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
    locked: saving,
  })

  const goTo = useCallback((step: KeepStep) => dispatch({ type: "goTo", step }), [])
  const askOnBack = useCallback(() => setLeaveTo(BACK), [])
  const {
    goBack,
    leave: leaveByBack,
    depart,
  } = useRecordFlowHistory("keep", KEEP_STEPS, state.step, goTo, {
    locked: saving,
    guard: { hold: hasAnythingToKeep(state), onAsk: askOnBack },
  })

  const clearAnswer = () => controls.answerPhoto(null)

  const tellNotShared = useTellNotShared()

  const keep = (to: string | null = null) =>
    void once(async () => {
      if (!readyToKeep(state, controls.choice, saving)) return
      // The save is followed, locked and spinning, on the moment page.
      if (state.step === "start") goTo("moment")
      setSaving(true)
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
        setSaving(false)
        return
      }
      // `saving` stays set while the page leaves, so nothing can be pressed twice.
      if (!mountedRef.current) {
        if (kept.failure) tellNotShared(kept.failure)
        return
      }
      if (kept.failure) {
        const names = faceNames(controls.sharing.connectionIds, controls.people.connections, tSharing("someone"))
        pendingShares.set(kept.id, { sharing: controls.sharing, failure: kept.failure, names })
      }
      const { href, replace } = afterKeepHref(kept.id, to, kept.failure === null)
      // Replaced, so Back never returns to an already kept moment.
      depart(() => (replace ? router.replace(href) : router.push(href)), { replace })
    })

  /** ✕ and every link out: ask only when there is something to keep, never mid-save. */
  const leaveFor = (href: string) => {
    if (saving) return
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
        className={cn(MOMENT_SCREEN, state.step === "moment" && MOMENT_SCREEN_PINNED)}
      >
        {state.step === "start" ? (
          <StartPage
            state={state}
            previewUrl={photo.previewUrl}
            onPick={(file) => {
              setFocusName(false)
              pickPhoto(saving, file, { dispatch, pick: photo.pick, clearAnswer })
            }}
            onPickSeveral={onPickSeveral}
            onRetryPhoto={photo.retry}
            onRemovePhoto={() => removePhoto(saving, { remove: photo.remove, clearAnswer })}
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
            onRemovePhoto={() => removePhoto(saving, { remove: photo.remove, clearAnswer })}
            onKeep={() => keep()}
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
            {readyToKeep(state, controls.choice, saving) && (
              <Button
                onClick={() => {
                  setLeaveTo(null)
                  // ✕ and Back keep as the bar does; a link is still followed.
                  keep(leaveTo === BACK || leaveTo === "/path" ? null : leaveTo)
                }}
                className="h-auto min-h-8 whitespace-normal"
              >
                {tSharing(`keep.${words.key}`, "values" in words ? words.values : undefined)}
              </Button>
            )}
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}
