"use client"

import { useEffect, useId, useRef, useState, useSyncExternalStore } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { Loader2 } from "lucide-react"
import { toast } from "sonner"
import { PeopleRow } from "@/components/moment/PeopleRow"
import { PeopleSheet } from "@/components/moment/PeopleSheet"
import { VoiceRow } from "@/components/moment/VoiceRow"
import { ShowToBanner } from "@/components/moment/ShowToBanner"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import { KeptDoors } from "@/components/record/kept/KeptDoors"
import { KeptFields } from "@/components/record/kept/KeptFields"
import { KeptNotice } from "@/components/record/kept/KeptNotice"
import { KeptObject } from "@/components/record/kept/KeptObject"
import { RetryLine } from "@/components/record/kept/RetryLine"
import { ShowBar } from "@/components/record/kept/ShowBar"
import { VoiceSheet } from "@/components/record/voice/VoiceSheet"
import { SharingRow } from "@/components/sharing/SharingRow"
import { SharingSheet } from "@/components/sharing/SharingSheet"
import { Button } from "@/components/ui/button"
import { useConnections } from "@/lib/data/useConnections"
import { useKeptFields } from "@/lib/data/useKeptFields"
import { useMoments } from "@/lib/data/useMoments"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { useShowProposals } from "@/lib/data/useShowProposals"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { useTellNotShared } from "@/lib/hooks/useTellNotShared"
import { useVoiceOnMoment } from "@/lib/hooks/useVoiceOnMoment"
import { useCanRecordVoice } from "@/lib/hooks/useVoiceRecorder"
import { completeHref, doneHref, keptDoors, type KeptAtOnce, type KeptDoor } from "@/lib/record/kept"
import { focusIfLost } from "@/lib/record/lost-focus"
import {
  pendingShares,
  pendingWords,
  retryPendingShare,
  shareAfterSaving,
  showMoment,
  showOneMore,
  showsPending,
  unsentFailure,
  type PendingShare,
  type RetryOutcome,
} from "@/lib/record/pending-share"
import { sentenceDoor } from "@/lib/record/sentence-door"
import { recorderGate } from "@/lib/record/recorder-gate"
import { sharingTurn } from "@/lib/record/sharing-turn"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"
import { cn } from "@/lib/utils"
import { isDialogOpen } from "@/lib/utils/open-dialog"
import type { Connection, Moment } from "@/lib/types"

type KeptMomentProps = {
  moment: Moment
  from: KeptAtOnce | null
}

/** Closes the keyboard, so that what the page answers is seen. */
function leaveTextField() {
  const field = document.activeElement
  if (field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement) field.blur()
}

/**
 * The kept page (#1516, F4, F5 and F12): the moment, who can see it, and what
 * can still be added. A share that failed is said here, with Retry; until it
 * succeeds the moment is private. After the camera or the microphone, the
 * moment's fields are drawn too, and every way out waits for them to be saved. Rules live in
 * `lib/record/kept.ts` and `lib/record/pending-share.ts`.
 */
export function KeptMoment({ moment, from }: KeptMomentProps) {
  const t = useTranslations("record.capture")
  const tKept = useTranslations("record.kept")
  const tFlow = useTranslations("record.flow")
  const tSharing = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()
  const tellNotShared = useTellNotShared()
  const { open: keyboardOpen } = useKeyboardOpen()
  const { setMomentAudience, showMomentTo } = useMoments()
  const momentId = moment.id

  const mountedRef = useRef(true)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  const goneRef = useRef(false)
  const leaveGone = () => {
    goneRef.current = true
    toast.error(tErrors("momentNotFound"))
    if (mountedRef.current) router.replace("/path")
  }

  const fields = useKeptFields(moment, {
    onGone: leaveGone,
    onLost: () => toast.error(tKept("changesUnchecked")),
  })

  const pending = useSyncExternalStore(
    pendingShares.subscribe,
    () => pendingShares.get(momentId),
    () => undefined,
  )
  // Only named people need the connections, to name them and to drop who is gone.
  const connections = useConnections(pending?.sharing.level === "people")

  const proposals = useShowProposals(moment)
  const canRecord = useCanRecordVoice()
  const voice = useVoiceOnMoment(moment)

  const [sharingOpen, setSharingOpen] = useState(false)
  /** The connection the sharing sheet opens with, when the line at the bottom opened it. */
  const [sharingPick, setSharingPick] = useState<string>()
  const openSharing = (pick?: string) => {
    setSharingPick(pick)
    setSharingOpen(true)
  }
  const [peopleOpen, setPeopleOpen] = useState(false)
  const [sharingBy, setSharingBy] = useState<"retry" | "show" | "line" | null>(null)
  const [savingAgain, setSavingAgain] = useState(false)
  const [leaving, setLeaving] = useState(false)
  const [gate] = useState(() => recorderGate(voice.isOpen))
  /** Counts the presses a failure answered: each brings the failure into view. */
  const [refused, setRefused] = useState(0)
  // Two presses in the same tick come before the buttons lock: one runs.
  const [shareOnce] = useState(() => singleFlight((job: () => Promise<void>) => job()))
  const [turn] = useState(sharingTurn)
  const [moveOnce] = useState(() => singleFlight((job: () => Promise<void>) => job()))

  /** Held while the page is on its way out, so that a second press adds nothing. */
  const releaseRef = useRef<(() => void) | null>(null)
  const hold = () =>
    new Promise<void>((resolve) => {
      releaseRef.current = resolve
    })
  useEffect(() => {
    // The browser's own Back can show this very page again, as it was left.
    const onPageShow = (event: PageTransitionEvent) => {
      if (!event.persisted) return
      releaseRef.current?.()
      gate.stay()
      setLeaving(false)
    }
    window.addEventListener("pageshow", onPageShow)
    return () => window.removeEventListener("pageshow", onPageShow)
  }, [gate])

  const headingId = useId()
  const headingRef = useRef<HTMLHeadingElement>(null)
  useEffect(() => headingRef.current?.focus({ preventScroll: true }), [])
  const focusHeading = () => headingRef.current?.focus({ preventScroll: true })
  const pageRef = useRef<HTMLElement>(null)

  // Shared since, from here or elsewhere: nothing is left to retry.
  const shared = pending !== undefined && !showsPending(pending, moment)
  useEffect(() => {
    if (shared) pendingShares.clear(momentId)
  }, [shared, momentId])

  const noticeRef = useRef<HTMLDivElement>(null)
  const failures = Number(showsPending(pending, moment)) + Number(fields.failure !== null)
  const seenRef = useRef({ failures: 0, refused: 0 })
  useEffect(() => {
    const seen = seenRef.current
    const isNew = failures > seen.failures || refused > seen.refused
    // Not while someone types: the bar's line says it over the keyboard, and
    // the notice comes into view once, when the keyboard closes.
    if (isNew && keyboardOpen) return
    seenRef.current = { failures, refused }
    if (isNew) noticeRef.current?.scrollIntoView({ block: "nearest" })
  }, [failures, refused, keyboardOpen])

  const share = (
    by: "retry" | "show" | "line",
    send: () => Promise<RetryOutcome>,
    { adds, onSent }: { adds?: PendingShare["adds"]; onSent?: () => void } = {},
  ) =>
    void shareOnce(async () => {
      if (!turn.take("share")) return
      setSharingBy(by)
      leaveTextField()
      const outcome = await shareAfterSaving(fields.flush, send)
      if (outcome.kind === "unsaved") {
        if (!mountedRef.current && !goneRef.current) tellNotShared(unsentFailure(momentId), adds?.name)
        turn.release("share")
        setSharingBy(null)
        setRefused((n) => n + 1)
        return
      }
      const left = !mountedRef.current || gate.leaving()
      // Never over another sheet: nothing was sent, so what asked stays for another press.
      const inTheWay = outcome.kind === "sheet" && !left && (isDialogOpen() || !gate.mayMove())
      if (inTheWay && by === "retry" && pending) pendingShares.set(momentId, pending)
      if (!inTheWay) onSent?.()
      if ((outcome.kind === "shared" && outcome.fewer) || outcome.kind === "notConnected") toast(tSharing("someoneGone"))
      if (outcome.kind === "onlyMe") toast(tSharing("staysWithYou"))
      if (outcome.kind === "gone") leaveGone()
      if (left) {
        if (outcome.kind === "failed") tellNotShared(outcome.failure, adds?.name)
        if (outcome.kind === "sheet") tellNotShared("refused", adds?.name)
      } else if (outcome.kind === "sheet" && !inTheWay) {
        turn.pass("sheet")
        openSharing(adds?.connectionId)
      }
      turn.release("share")
      if (!mountedRef.current) return
      if (outcome.kind === "failed") {
        // The people read again drop the one who is gone.
        if (outcome.personGone) {
          connections.reload()
          proposals.reload()
        }
        setRefused((n) => n + 1)
      }
      // The pressed button is gone with its bar.
      if (outcome.kind === "shared" && by === "show") headingRef.current?.focus({ preventScroll: true })
      setSharingBy(null)
    })

  const known = connections.ready && !connections.loading && !connections.error
  const retryShare = () => {
    if (pending?.adds) return showToOne(pending.adds, "retry", known ? connections.connections : null)
    share("retry", () =>
      retryPendingShare(momentId, {
        knownIds: known ? connections.connections.map((c) => c.id) : null,
        share: (sharing) => setMomentAudience(momentId, sharing),
      }),
    )
  }

  const show = ({ sharing, people, save }: SharingChoiceControls) => {
    const names = faceNames(sharing.connectionIds, people.connections, tSharing("someone"))
    share("show", () => showMoment(momentId, sharing, () => save(momentId), names))
  }

  /** One more person, once the typed fields are saved. */
  const showToOne = (
    adds: NonNullable<PendingShare["adds"]>,
    by: "line" | "retry",
    list: readonly Connection[] | null,
    onSent?: () => void,
  ) =>
    share(by, () => showOneMore(momentId, adds, () => showMomentTo(momentId, adds.connectionId, list)), { adds, onSent })

  const showNext = () => {
    const { next, connections: list, settle } = proposals
    if (!next) return
    const name = next.connection.peer.displayName.trim() || tSharing("someone")
    showToOne({ connectionId: next.connection.id, name }, "line", list, () => settle(next.soulId))
  }

  const saveAgain = async () => {
    setSavingAgain(true)
    await fields.flush()
    setSavingAgain(false)
  }

  /** Every way on: what was typed is saved first, or the page stays. */
  const afterSaving = (move: () => void | Promise<void>, out?: "done" | "complete") =>
    moveOnce(async () => {
      if (out ? !gate.leave() : !gate.mayMove()) return
      setLeaving(out === "done")
      leaveTextField()
      const saved = await fields.flush()
      // Left meanwhile: they are not pulled back.
      if (!mountedRef.current) return
      // The recorder came first: its page stays, and no sheet opens over it.
      if (saved && gate.mayMove()) return move()
      gate.stay()
      setLeaving(false)
      if (!saved) setRefused((n) => n + 1)
    })

  const askSharing = async () => {
    if (!turn.take("sheet")) return
    let opened = false
    await afterSaving(() => {
      opened = true
      openSharing()
    })
    if (!opened) turn.release("sheet")
  }

  const done = () =>
    void afterSaving(() => {
      router.replace(doneHref(momentId, from))
      return hold()
    }, "done")

  const pick = (door: KeptDoor) => {
    if (door === "voice") {
      // The microphone is asked for in this very tap: nothing is waited for.
      if (!gate.mayRecord()) return
      void fields.flush()
      voice.open()
      return
    }
    void afterSaving(() => {
      if (door === "people") {
        // The sharing sheet may have opened during the save.
        if (!isDialogOpen()) setPeopleOpen(true)
        return
      }
      sentenceDoor.open(momentId)
      router.push(completeHref(momentId, from))
      // A second entry would be one too many to go back over.
      return hold()
    }, door === "people" ? undefined : "complete")
  }

  // Retry goes with its notice: the row in its place takes the focus, or the heading.
  const sharingRef = useRef<HTMLDivElement>(null)
  const noticeShown = showsPending(pending, moment)
  const hadNoticeRef = useRef(false)
  useEffect(() => {
    if (hadNoticeRef.current && !noticeShown) {
      focusIfLost(document, sharingRef.current?.querySelector("button") ?? headingRef.current)
    }
    hadNoticeRef.current = noticeShown
  }, [noticeShown])

  // So does the fields' Retry, once they are saved.
  const saveFailed = fields.failure !== null
  const hadSaveFailedRef = useRef(false)
  useEffect(() => {
    if (hadSaveFailedRef.current && !saveFailed) focusIfLost(document, headingRef.current)
    hadSaveFailedRef.current = saveFailed
  }, [saveFailed])

  // The people door goes once someone is noted: the sheet closes onto their row.
  const peopleRef = useRef<HTMLDivElement>(null)

  const words = showsPending(pending, moment)
    ? pendingWords(
        pending,
        known ? faceNames(pending.sharing.connectionIds, connections.connections, tSharing("someone")) : null,
      )
    : null
  const shareNotice = words && <KeptNotice words={words} retrying={sharingBy !== null} onRetry={retryShare} />
  const sharingRow = moment.sharing && (
    <div ref={sharingRef}>
      <SharingRow sharing={moment.sharing} onOpen={() => void askSharing()} />
    </div>
  )
  const peopleAndDoors = (
    <>
      {moment.soul_ids.length > 0 && (
        <div ref={peopleRef}>
          <PeopleRow moment={moment} onOpen={() => pick("people")} />
        </div>
      )}
      <KeptDoors doors={keptDoors(moment, canRecord && !voice.kept)} onPick={pick} />
    </>
  )
  const doneButton = (
    <Button variant="outline" onClick={done} className="h-11 rounded-full px-5 font-semibold">
      {leaving && from && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
      {tFlow("done")}
    </Button>
  )
  const onlyMe = moment.sharing?.level === "secret"
  const barAsks = from !== null && onlyMe
  const lineHidden =
    barAsks || noticeShown || sharingOpen || peopleOpen || voice.phase !== "closed" || keyboardOpen || leaving || (sharingBy !== null && sharingBy !== "line")
  const proposal = lineHidden ? null : proposals.next
  const line = (
    <ShowToBanner
      // Over <main>'s padding, which a sticky element stops at.
      className="-bottom-[calc(2rem+var(--safe-area-bottom))] -mx-4"
      proposal={proposal}
      busy={sharingBy === "line"}
      onShow={showNext}
      onNo={() => proposal && proposals.settle(proposal.soulId)}
      focusAfter={() => sharingRef.current?.querySelector("button") ?? headingRef.current}
    />
  )
  const sheets = (
    <>
      <SharingSheet
        moment={moment}
        open={sharingOpen}
        onOpenChange={(open) => {
          if (!open) turn.release("sheet")
          setSharingOpen(open)
        }}
        initialPick={sharingPick}
        // The line that opened it is gone.
        finalFocus={() => (sharingPick && sharingRef.current?.querySelector("button")) || true}
      />
      {/* Keyed: a choice staged for one moment is never saved on another. */}
      <PeopleSheet
        key={moment.id}
        moment={moment}
        open={peopleOpen}
        onOpenChange={setPeopleOpen}
        // The bar asks who sees it already, with them first.
        onSaved={(added) => !barAsks && proposals.offer(added)}
        finalFocus={() => peopleRef.current?.querySelector("button") ?? true}
      />
      {/* The door that opened it is gone once the voice is there. */}
      <VoiceSheet
        capture={voice}
        finalFocus={() => pageRef.current?.querySelector<HTMLElement>("audio ~ * button") ?? true}
      />
    </>
  )

  if (from) {
    const failure = fields.failure && tErrors(fields.failure)
    return (
      <section
        ref={pageRef}
        aria-labelledby={headingId}
        // With no bar, the page ends above the bottom edge by itself.
        className={cn(MOMENT_SCREEN, MOMENT_SCREEN_PINNED, !onlyMe && !proposal && "pb-[calc(1rem+var(--safe-area-bottom))]")}
      >
        <header className="grid grid-cols-[1fr_auto_1fr] items-center gap-2">
          <h1 id={headingId} ref={headingRef} tabIndex={-1} className="col-start-2 text-lg font-semibold outline-none">
            {moment.snaps.length > 0
              ? tKept("photoTitle")
              : moment.voice
                ? tKept("voiceTitle")
                : t("momentTitle")}
          </h1>
          <div className="flex justify-end">{doneButton}</div>
        </header>

        <KeptFields
          moment={moment}
          fields={fields}
          // A save read back before the share landed would put Me on screen again.
          locked={sharingBy !== null}
          onVoiceRemoved={focusHeading}
          notice={
            (failure || shareNotice) && (
              <div ref={noticeRef} className="flex flex-col gap-2">
                {failure && <RetryLine message={failure} retrying={savingAgain} onRetry={() => void saveAgain()} />}
                {shareNotice}
              </div>
            )
          }
        >
          {/* Over the keyboard, keeps the field focused: closing it first would move the row from under the finger. */}
          <div
            onMouseDown={(event) => keyboardOpen && event.preventDefault()}
            className="flex flex-col gap-3.5"
          >
            {!onlyMe && sharingRow}
            {peopleAndDoors}
          </div>
        </KeptFields>

        {onlyMe && (
          <ShowBar
            moment={moment}
            draft={fields.draft}
            note={keyboardOpen && failure ? failure : undefined}
            blocked={sharingBy === "retry"}
            busy={sharingBy === "show"}
            onShow={show}
          />
        )}
        {line}
        {sheets}
      </section>
    )
  }

  return (
    // Down to the screen's bottom edge, where the line sits.
    <section
      ref={pageRef}
      aria-labelledby={headingId}
      className={cn(MOMENT_SCREEN, "gap-4", !proposal && "pb-[calc(2rem+var(--safe-area-bottom))]")}
    >
      <h1 id={headingId} ref={headingRef} tabIndex={-1} className="sr-only">
        {t("momentTitle")}
      </h1>
      <div className="flex justify-end">{doneButton}</div>

      <KeptObject moment={moment} />
      {moment.voice && <VoiceRow key={moment.voice.id} moment={moment} onRemoved={focusHeading} />}

      {/* In the row's place: after a lost answer it must not read "Only you". */}
      {shareNotice ?? sharingRow}

      {peopleAndDoors}
      {line}
      {sheets}
    </section>
  )
}
