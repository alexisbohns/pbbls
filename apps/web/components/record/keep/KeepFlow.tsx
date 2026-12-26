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
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useMoments } from "@/lib/data/useMoments"
import { useSharingChoice } from "@/lib/data/useSharingChoice"
import { useCapturePhoto } from "@/lib/hooks/useCapturePhoto"
import { useRecordFlowHistory } from "@/lib/hooks/useRecordFlowHistory"
import { useRetiredComposerDraftCleanup } from "@/lib/hooks/useRetiredComposerDraftCleanup"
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
  shareAgain,
  type KeepStep,
} from "@/lib/record/keep-flow"
import { saveOnce } from "@/lib/record/keep-photo"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"
import { saveWords } from "@/lib/sharing/save-words"
import { cn } from "@/lib/utils"

type Saving = "save" | "complete" | null

/** A kept moment whose sharing failed, and where it was leading. */
type Unshared = { id: string; href: string; then: "save" | "complete" }

/**
 * `/record` (#1516): the start page, then the moment page, kept with one
 * `save_moment` and then, when someone else is to see it, one
 * `set_moment_audience` (F12). `start` is where the flow opened: on the moment
 * page, Back leaves it.
 *
 * The photo is the moment's once the save succeeds. A failed share leaves the
 * moment kept and private, and is retried alone. Leaving asks only when there
 * is something to keep. Rules live in `lib/record/keep-flow.ts`.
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
  const [leaveTo, setLeaveTo] = useState<string | null>(null)
  const [unshared, setUnshared] = useState<Unshared | null>(null)
  const [retrying, setRetrying] = useState(false)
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

  const photo = useCapturePhoto({
    uploadSnap,
    findMomentBySnap,
    removeSnapFiles,
    onPhoto: dispatch,
    onCaptureDate: (value) => dispatch({ type: "applyCaptureDate", value }),
    locked: saving !== null,
  })

  const goTo = useCallback((step: KeepStep) => dispatch({ type: "goTo", step }), [])
  const { goBack } = useRecordFlowHistory(KEEP_STEPS, state.step, goTo, { locked: saving !== null })

  const leave = (href: string, then: "save" | "complete") => {
    // Replaced, so Back never returns to an already kept moment.
    if (then === "complete") router.replace(href)
    else router.push(href)
  }

  /** For a share that failed with no page left to say so. */
  const tellNotShared = () =>
    toast.error(tSharing("failedTitle"), { description: tSharing("keptNotShared") })

  const keep = (then: "save" | "complete", to: string | null = null) =>
    void once(async () => {
      if (!readyToKeep(state, controls.choice, saving !== null)) return
      // The save is followed, locked and spinning, on the moment page.
      if (state.step === "start") goTo("moment")
      setSaving(then)
      setSaveError(null)
      let kept: { id: string; shared: boolean }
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
        dispatch({ type: "goTo", step: "moment" })
        setSaveError(tErrors(momentErrorKey(err)))
        setSaving(null)
        return
      }
      // `saving` stays set while the page leaves, so nothing can be pressed twice.
      if (!mountedRef.current) {
        if (!kept.shared) tellNotShared()
        return
      }
      const href = afterKeepHref(kept.id, then, to)
      if (kept.shared) leave(href, then)
      else setUnshared({ id: kept.id, href, then })
    })

  const retryShare = ({ id, href, then }: Unshared) =>
    void once(async () => {
      setRetrying(true)
      const outcome = await shareAgain(controls.sharing.level, () => controls.save(id))
      if (outcome === "failed") {
        if (mountedRef.current) setRetrying(false)
        else tellNotShared()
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
  const discard = (href: string) => {
    setLeaveTo(null)
    photo.discard()
    router.push(href)
  }

  // The close dialog's keep button names who will see it, as the bar does.
  const { level, connectionIds } = controls.choice
  const picked = level === "people" ? connectionIds : []
  const words = saveWords(controls.sharing, faceNames(picked, controls.people.connections, tSharing("someone")))

  return (
    <>
      <section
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
              pickPhoto(saving !== null, file, { dispatch, pick: photo.pick })
            }}
            onRetryPhoto={photo.retry}
            onRemovePhoto={photo.remove}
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
            onRemovePhoto={photo.remove}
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
                  keep("save", leaveTo === "/path" ? null : leaveTo)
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
        title={tSharing("failedTitle")}
        message={tSharing("failedKeptMessage")}
        retrying={retrying}
        onRetry={() => unshared && retryShare(unshared)}
        onSkip={() => unshared && leave(unshared.href, unshared.then)}
      />
    </>
  )
}
