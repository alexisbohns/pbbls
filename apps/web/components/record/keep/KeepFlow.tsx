"use client"

import { useCallback, useEffect, useReducer, useRef, useState, type MouseEvent } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { BatchFlow } from "@/components/record/batch/BatchFlow"
import { MomentPage } from "@/components/record/keep/MomentPage"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import { StartPage } from "@/components/record/keep/StartPage"
import { KeepHeader } from "@/components/record/keep/KeepHeader"
import { VoiceRecorder } from "@/components/record/voice/VoiceRecorder"
import { VoiceSheet } from "@/components/record/voice/VoiceSheet"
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
import { useLostSave } from "@/lib/hooks/useLostSave"
import { useVoiceCapture } from "@/lib/hooks/useVoiceCapture"
import { useCanRecordVoice } from "@/lib/hooks/useVoiceRecorder"
import { useWarnBeforeUnload } from "@/lib/hooks/useWarnBeforeUnload"
import {
  KEEP_STEPS,
  afterKeepHref,
  initialKeepState,
  keepContent,
  keepMoment,
  keepReducer,
  leaveHow,
  pickPhoto,
  readyToKeep,
  removePhoto,
  unsavedNotice,
  type KeepStep,
} from "@/lib/record/keep-flow"
import { saveOnce } from "@/lib/record/keep-photo"
import { keptHref } from "@/lib/record/kept"
import { pendingShares } from "@/lib/record/pending-share"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"
import { saveWords } from "@/lib/sharing/save-words"
import { cn } from "@/lib/utils"
import { inAppLinkHref } from "@/lib/utils/in-app-link"
import type { VoiceNote } from "@/lib/types"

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
 *
 * A voice said from the start page is a moment as soon as it stops (F5). Said
 * on the moment page, it waits there for the button.
 */
function OneMomentFlow({ start, cameBack, onPickSeveral }: OneMomentFlowProps) {
  const t = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tSharing = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const tVoice = useTranslations("voice.recorder")
  const router = useRouter()

  const { saveMoment, uploadSnap, findMomentBySnap, findMomentByVoice, removeSnapFiles } = useMoments()
  /** The voices sent by a save whose answer was lost. */
  const saves = useLostSave()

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

  const goTo = useCallback((step: KeepStep) => dispatch({ type: "goTo", step }), [])

  const voice = useVoiceCapture({
    saves,
    madeMoment: true,
    keep: async (file, to) => {
      if (state.step === "moment") {
        dispatch({ type: "setVoice", voice: file })
        return
      }
      const note = await file.upload()
      const id = await saves.send(note.id, (earlier) =>
        saveOnce(
          { saveMoment, findMomentBySnap, findMomentByVoice },
          captureSavePayload({ name: "", happenedAt: file.startedAt, snap: undefined, voice: note }),
          earlier,
        ),
      )
      if (!mountedRef.current) return
      if (to) depart(() => router.push(to))
      else depart(() => router.replace(keptHref(id, "voice")), { replace: true })
      // Busy until the page is gone, so that the start page does not show again.
      await new Promise<never>(() => {})
    },
    onLeave: (to) => {
      if (to) depart(() => router.push(to))
    },
  })
  const canRecord = useCanRecordVoice()
  const recorderOpen = voice.phase !== "closed"
  /** The recorder takes the start page's whole screen, and is a sheet over the moment page. */
  const recorderInFull = recorderOpen && state.step === "start"
  useWarnBeforeUnload(state.voice !== null)

  const { close: closeRecorder } = voice
  useEffect(() => {
    if (!recorderInFull) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") closeRecorder()
    }
    document.addEventListener("keydown", onKey)
    return () => document.removeEventListener("keydown", onKey)
  }, [recorderInFull, closeRecorder])

  // The other page's focused element is gone: its heading takes over, with no
  // keyboard and no scroll. Not on arrival, nor where the name is focused.
  const sectionRef = useRef<HTMLElement>(null)
  const shown = recorderInFull ? "voice" : state.step
  const shownRef = useRef(cameBack ? null : shown)
  useEffect(() => {
    if (shownRef.current === shown) return
    shownRef.current = shown
    if (shown === "moment" && focusName) return
    sectionRef.current?.querySelector("h1")?.focus({ preventScroll: true })
  }, [shown, focusName])

  const photo = useCapturePhoto({
    uploadSnap,
    findMomentBySnap,
    removeSnapFiles,
    onPhoto: dispatch,
    onCaptureDate: (value) => dispatch({ type: "applyCaptureDate", value }),
    locked: saving,
  })

  const onBackRef = useRef(() => {})
  const askOnBack = useCallback(() => onBackRef.current(), [])
  const {
    goBack,
    leave: leaveByBack,
    depart,
  } = useRecordFlowHistory("keep", KEEP_STEPS, state.step, goTo, {
    locked: saving || voice.phase === "keeping",
    guard: { hold: leaveHow(state, saves.has()) !== "go", covered: recorderOpen, onAsk: askOnBack },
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
      let note: VoiceNote | undefined
      try {
        note = await state.voice?.upload()
      } catch (err) {
        console.error("[record] uploading the voice failed", err)
        if (!mountedRef.current) {
          toast.error(t(lostSaveRef.current ? "unchecked" : "notKept"))
          return
        }
        setSaveError(tVoice("notKept"))
        setSaving(false)
        return
      }
      // Taken away since a save whose answer was lost: that moment may hold it.
      const voiceGone = saves.has() && !note
      let kept: { id: string; failure: ShareFailure | null }
      try {
        kept = await keepMoment({
          save: () =>
            saves.send(note?.id, (earlier) =>
              saveOnce(
                { saveMoment, findMomentBySnap, findMomentByVoice },
                {
                  ...captureSavePayload({
                    name: state.name,
                    description: state.description,
                    happenedAt: state.happenedAt,
                    snap: state.snap,
                    voice: note,
                  }),
                  ...(voiceGone && { remove_voice: true }),
                },
                earlier,
              ),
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

  const leaveOrAsk = (to: string | typeof BACK) => {
    const how = leaveHow(state, saves.has())
    if (how === "ask") setLeaveTo(to)
    else if (how === "giveUp" || to === BACK) discard(to)
    else router.push(to)
  }
  useEffect(() => {
    onBackRef.current = () => {
      // Closing the recorder leads back to the page under it.
      if (recorderOpen) closeRecorder()
      else leaveOrAsk(BACK)
    }
  })

  /** ✕ and every link out: ask only when there is something to keep, never mid-save. */
  const leaveFor = (href: string) => {
    if (saving) return
    if (recorderOpen) return void closeRecorder(href)
    leaveOrAsk(href)
  }

  // The faces row links to Connections when there is no one to pick.
  const askBeforeLink = (event: MouseEvent) => {
    const href = inAppLinkHref(event)
    if (!href) return
    event.preventDefault()
    leaveFor(href)
  }

  const close = () => leaveFor("/path")

  /** Takes back what a save whose answer was lost may have kept. */
  const undoLostSave = () => {
    if (!saves.has()) return
    // The moment stays when it holds a name, words or a photo: the path tells.
    void saves.undo(true).then((undone) => {
      if (undone !== "gone") toast.error(t("unchecked"))
    })
  }

  /** The only path that deletes the uploaded files on purpose. */
  function discard(to: string | typeof BACK) {
    setLeaveTo(null)
    photo.discard()
    if (state.voice && !saves.has(state.voice.voiceId)) state.voice.discard()
    undoLostSave()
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
        className={cn(
          MOMENT_SCREEN,
          state.step === "moment" && MOMENT_SCREEN_PINNED,
          recorderInFull && "pb-[calc(2rem+var(--safe-area-bottom))]",
        )}
      >
        {recorderInFull ? (
          <>
            <KeepHeader title={tVoice("title")} onClose={() => closeRecorder()} />
            <VoiceRecorder {...voice} />
          </>
        ) : state.step === "start" ? (
          <StartPage
            state={state}
            previewUrl={photo.previewUrl}
            onPick={(file) => {
              setFocusName(false)
              pickPhoto(saving, file, { dispatch, pick: photo.pick, clearAnswer })
            }}
            onPickSeveral={(files) => {
              // The board takes the place of this page, and of what it knows.
              undoLostSave()
              onPickSeveral(files)
            }}
            onRetryPhoto={photo.retry}
            onRemovePhoto={() => removePhoto(saving, { remove: photo.remove, clearAnswer })}
            onWrite={() => {
              setFocusName(state.photo === "none")
              goTo("moment")
            }}
            onRecord={canRecord ? voice.open : undefined}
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
            onAddVoice={canRecord ? voice.open : undefined}
            onRemoveVoice={() => {
              // One that a lost save may have taken keeps its file until the next save, or the discard.
              if (state.voice && !saves.has(state.voice.voiceId)) state.voice.discard()
              dispatch({ type: "setVoice", voice: null })
            }}
            onKeep={() => keep()}
            onBack={start === "start" ? goBack : undefined}
            onClose={close}
          />
        )}
      </section>

      {state.step === "moment" && (
        <VoiceSheet
          capture={voice}
          // The row that opened it gives its place to the voice.
          finalFocus={() => sectionRef.current?.querySelector<HTMLElement>("[data-voice] button") ?? true}
        />
      )}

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
