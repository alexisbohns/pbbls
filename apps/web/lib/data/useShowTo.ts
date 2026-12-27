"use client"

import { useEffect, useRef, useState } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useMoments } from "@/lib/data/useMoments"
import type { ShowProposals } from "@/lib/data/useShowProposals"
import { singleFlight } from "@/lib/record/single-flight"
import { acceptShow } from "@/lib/sharing/proposals"
import { showFailureOf } from "@/lib/sharing/show-failure"
import type { Moment } from "@/lib/types"

/**
 * The moment page's answers to "Show this moment to Tom too?": a failure stays
 * in the line, and Show tries again. `onSheet` opens the sharing sheet with
 * them picked, for a photo that must be asked about.
 */
export function useShowTo(moment: Moment, proposals: ShowProposals, onSheet: (connectionId: string) => void) {
  const t = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const { currentMoment, setMomentAudience } = useMoments()
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<{ soulId: string; message: string } | null>(null)
  const lostAnswer = useRef(false)
  // Two presses in the same tick come before the button locks: one runs.
  const [once] = useState(() => singleFlight((job: () => Promise<void>) => job()))

  const mounted = useRef(true)
  useEffect(() => {
    mounted.current = true
    return () => {
      mounted.current = false
    }
  }, [])

  const { next, connections, settle, reload } = proposals

  const show = () =>
    void once(async () => {
      const now = currentMoment(moment.id)
      if (!next || !now) return
      const answer = acceptShow(now, next.connection.id, connections)
      if (answer.kind !== "share") {
        settle(next.soulId)
        if (answer.kind === "sheet") onSheet(answer.connectionId)
        return
      }
      setBusy(true)
      setFailed(null)
      try {
        await setMomentAudience(now.id, answer.sharing)
        lostAnswer.current = false
        settle(next.soulId)
      } catch (err) {
        console.error("[show-to] sharing failed", err)
        // The connections read again drop whoever is gone, and the line with them.
        if (momentErrorKey(err) === "personGone") {
          reload()
          toast.error(t("someoneGone"))
          return
        }
        const failure = showFailureOf(err, lostAnswer.current)
        lostAnswer.current = "sharing" in failure && failure.sharing === "keptUnchecked"
        const message = "sharing" in failure ? t(failure.sharing) : tErrors(failure.error)
        setFailed({ soulId: next.soulId, message })
        if (!mounted.current) toast.error(message)
      } finally {
        setBusy(false)
      }
    })

  return {
    show,
    refuse: () => next && settle(next.soulId),
    busy,
    error: failed && failed.soulId === next?.soulId ? failed.message : null,
  }
}
