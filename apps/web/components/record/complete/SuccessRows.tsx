"use client"

import { useEffect, useRef, useState } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { CollectionSheet } from "@/components/record/CollectionSheet"
import { RetryLine } from "@/components/record/kept/RetryLine"
import { SharingRow } from "@/components/sharing/SharingRow"
import { SharingSheet } from "@/components/sharing/SharingSheet"
import type { CompletePebblePayload } from "@/lib/data/moment-payloads"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useCollections } from "@/lib/data/useCollections"
import { useMoments } from "@/lib/data/useMoments"
import { collectionPayload } from "@/lib/record/success"
import type { CompletedMoment } from "@/lib/types"

type SuccessRowsProps = {
  moment: CompletedMoment
  /** What made the pebble: the collection is saved by sending it whole again. */
  sent: CompletePebblePayload
  /** No karma pill over the quiet screen. */
  quiet: boolean
  /** While the collection is being saved, which holds the way out. */
  saving: boolean
  onSaving: (saving: boolean) => void
}

/** What can still be said of a pebble just made (spec F25): its collection, and who sees the moment. */
export function SuccessRows({ moment, sent, quiet, saving, onSaving }: SuccessRowsProps) {
  const tErrors = useTranslations("moment.errors")
  const t = useTranslations("record.collection")
  const { collections } = useCollections()
  const { completePebble } = useMoments()
  const [picked, setPicked] = useState<string[]>(moment.pebble.collection_ids)
  const [error, setError] = useState<string | null>(null)
  const [sharingOpen, setSharingOpen] = useState(false)

  const mountedRef = useRef(true)
  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  const saveCollection = async (ids: string[]) => {
    if (saving) return
    setPicked(ids)
    onSaving(true)
    try {
      await completePebble(
        collectionPayload(sent, ids),
        { reason: "pebble_enriched", ...(quiet && { onKarmaEarned: () => {} }) },
      )
      setError(null)
    } catch (err) {
      console.error("[success-rows] saving the collection failed", err)
      const message = tErrors(momentErrorKey(err))
      setError(message)
      // Left by the browser's Back: no screen to say it on.
      if (!mountedRef.current) toast.error(t("notSaved"), { description: message })
    } finally {
      onSaving(false)
    }
  }

  return (
    <div className="flex w-full flex-col gap-2">
      <CollectionSheet value={picked} onChange={(ids) => void saveCollection(ids)} collections={collections} saving={saving} />
      {error && <RetryLine message={error} retrying={saving} onRetry={() => void saveCollection(picked)} />}
      {moment.sharing && <SharingRow sharing={moment.sharing} onOpen={() => setSharingOpen(true)} />}
      <SharingSheet moment={moment} open={sharingOpen} onOpenChange={setSharingOpen} />
    </div>
  )
}
