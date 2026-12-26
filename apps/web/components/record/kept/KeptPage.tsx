"use client"

import { useEffect, useRef, useState, useSyncExternalStore } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { PeopleRow } from "@/components/moment/PeopleRow"
import { PeopleSheet } from "@/components/moment/PeopleSheet"
import { KeptDoors } from "@/components/record/kept/KeptDoors"
import { KeptNotice } from "@/components/record/kept/KeptNotice"
import { KeptObject } from "@/components/record/kept/KeptObject"
import { SharingRow } from "@/components/sharing/SharingRow"
import { SharingSheet } from "@/components/sharing/SharingSheet"
import { Button } from "@/components/ui/button"
import { useConnections } from "@/lib/data/useConnections"
import { useMoment } from "@/lib/data/useMoment"
import { useMoments } from "@/lib/data/useMoments"
import { useTellNotShared } from "@/lib/hooks/useTellNotShared"
import { completeHref, doneHref, keptDoors, keptView, type KeptDoor } from "@/lib/record/kept"
import { pendingShares, pendingWords, retryPendingShare, showsPending } from "@/lib/record/pending-share"
import { singleFlight } from "@/lib/record/single-flight"
import { faceNames } from "@/lib/sharing/faces"

type KeptPageProps = {
  /** The kept moment, lowercased. */
  momentId: string
  /** `camera` when the shot kept it: Done then returns Home. */
  from: "camera" | null
}

/**
 * The kept page (#1516, F4 and F12): the moment, who can see it, and what can
 * still be added. A share that failed is said here, with Retry; until it
 * succeeds the moment is private. A moment that is gone leads to the Path.
 * Rules live in `lib/record/kept.ts` and `lib/record/pending-share.ts`.
 */
export function KeptPage({ momentId, from }: KeptPageProps) {
  const t = useTranslations("record.capture")
  const tFlow = useTranslations("record.flow")
  const tSharing = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const router = useRouter()
  const tellNotShared = useTellNotShared()

  const { moment, loading } = useMoment(momentId)
  const { setMomentAudience } = useMoments()
  const view = keptView(loading, moment)

  const pending = useSyncExternalStore(
    pendingShares.subscribe,
    () => pendingShares.get(momentId),
    () => undefined,
  )
  // Only named people need the connections, to name them and to drop who is gone.
  const connections = useConnections(pending?.sharing.level === "people")

  const [sharingOpen, setSharingOpen] = useState(false)
  const [peopleOpen, setPeopleOpen] = useState(false)
  const [retrying, setRetrying] = useState(false)
  // Two presses in the same tick come before the buttons lock: one runs.
  const [retryOnce] = useState(() => singleFlight((job: () => Promise<void>) => job()))
  const [leaveOnce] = useState(() => singleFlight((job: () => Promise<void>) => job()))

  const mountedRef = useRef(true)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  const headingRef = useRef<HTMLHeadingElement>(null)
  useEffect(() => {
    if (view === "kept") headingRef.current?.focus({ preventScroll: true })
  }, [view])

  useEffect(() => {
    if (view !== "gone") return
    // Read here, not from the render: said once, even when the effect runs twice.
    const left = pendingShares.get(momentId)
    if (left) {
      pendingShares.clear(momentId)
      tellNotShared(left.failure)
    }
    router.replace("/path")
  }, [view, momentId, router, tellNotShared])

  // Shared since, from here or elsewhere: nothing is left to retry.
  const shared = pending !== undefined && moment !== undefined && !showsPending(pending, moment)
  useEffect(() => {
    if (shared) pendingShares.clear(momentId)
  }, [shared, momentId])

  if (view === "loading" || !moment) {
    return <p className="py-12 text-center text-sm text-muted-foreground">{tFlow("loading")}</p>
  }

  const retry = () =>
    void retryOnce(async () => {
      setRetrying(true)
      const known = connections.ready && !connections.loading && !connections.error
      const outcome = await retryPendingShare(momentId, {
        knownIds: known ? connections.connections.map((c) => c.id) : null,
        share: (sharing) => setMomentAudience(momentId, sharing),
      })
      if (outcome.kind === "shared" && outcome.fewer) toast(tSharing("someoneGone"))
      if (outcome.kind === "onlyMe") toast(tSharing("staysWithYou"))
      if (outcome.kind === "gone") toast.error(tErrors("momentNotFound"))
      if (!mountedRef.current) {
        if (outcome.kind === "failed") tellNotShared(outcome.failure)
        return
      }
      if (outcome.kind === "gone") router.replace("/path")
      // The people read again drop the one who is gone.
      if (outcome.kind === "failed" && outcome.personGone) connections.reload()
      setRetrying(false)
    })

  // Held: the page is on its way out, and a second press adds nothing.
  const done = () =>
    void leaveOnce(() => {
      router.replace(doneHref(momentId, from))
      return new Promise<void>(() => {})
    })

  const pick = (door: KeptDoor) => {
    if (door === "people") setPeopleOpen(true)
    else router.push(completeHref(momentId, from))
  }

  const words = showsPending(pending, moment)
    ? pendingWords(
        pending,
        faceNames(pending.sharing.connectionIds, connections.connections, tSharing("someone")),
      )
    : null

  return (
    <section aria-label={t("aria")} className="mx-auto flex w-full max-w-lg flex-col gap-4">
      <h1 ref={headingRef} tabIndex={-1} className="sr-only">
        {t("momentTitle")}
      </h1>
      <div className="flex justify-end">
        <Button variant="outline" onClick={done} className="h-11 rounded-full px-5 font-semibold">
          {tFlow("done")}
        </Button>
      </div>

      <KeptObject moment={moment} />

      {/* In the row's place: after a lost answer it must not read "Only you". */}
      {words ? (
        <KeptNotice words={words} retrying={retrying} onRetry={retry} />
      ) : (
        moment.sharing && <SharingRow sharing={moment.sharing} onOpen={() => setSharingOpen(true)} />
      )}

      {moment.soul_ids.length > 0 && <PeopleRow moment={moment} onOpen={() => setPeopleOpen(true)} />}

      <KeptDoors doors={keptDoors(moment)} onPick={pick} />

      <SharingSheet moment={moment} open={sharingOpen} onOpenChange={setSharingOpen} />

      {/* Keyed: a choice staged for one moment is never saved on another. */}
      <PeopleSheet key={moment.id} moment={moment} open={peopleOpen} onOpenChange={setPeopleOpen} />
    </section>
  )
}
