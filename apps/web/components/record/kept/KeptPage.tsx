"use client"

import { useEffect } from "react"
import { useRouter } from "next/navigation"
import { useTranslations } from "next-intl"
import { KeptMoment } from "@/components/record/kept/KeptMoment"
import { useMoment } from "@/lib/data/useMoment"
import { useTellNotShared } from "@/lib/hooks/useTellNotShared"
import { keptView, type KeptAtOnce } from "@/lib/record/kept"
import { pendingShares } from "@/lib/record/pending-share"

type KeptPageProps = {
  /** The kept moment, lowercased. */
  momentId: string
  /** `camera` or `voice` when that kept it: its fields are drawn. */
  from: KeptAtOnce | null
}

/** `/record/kept/[id]`: the moment once the store has it. One that is gone leads to the Path. */
export function KeptPage({ momentId, from }: KeptPageProps) {
  const tFlow = useTranslations("record.flow")
  const router = useRouter()
  const tellNotShared = useTellNotShared()
  const { moment, loading } = useMoment(momentId)
  const view = keptView(loading, moment)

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

  if (!moment) {
    return <p className="py-12 text-center text-sm text-muted-foreground">{tFlow("loading")}</p>
  }
  return <KeptMoment moment={moment} from={from} />
}
