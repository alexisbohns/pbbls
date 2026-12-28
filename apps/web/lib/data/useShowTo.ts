"use client"

import { useEffect, useRef, useState } from "react"
import { useTranslations } from "next-intl"
import { toast } from "sonner"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useMoments } from "@/lib/data/useMoments"
import type { ShowProposals } from "@/lib/data/useShowProposals"
import { useTellNotShared } from "@/lib/hooks/useTellNotShared"
import { singleFlight } from "@/lib/record/single-flight"
import { showFailureOf } from "@/lib/sharing/show-failure"
import type { Moment } from "@/lib/types"
import { isDialogOpen } from "@/lib/utils/open-dialog"

/**
 * The moment page's answers to "Show this moment to Tom too?": a failure stays
 * in the line, and Show tries again. `onSheet` opens the sharing sheet with
 * them picked, for a photo that must be asked about.
 */
export function useShowTo(moment: Moment, proposals: ShowProposals, onSheet: (connectionId: string) => void) {
  const t = useTranslations("sharing")
  const tErrors = useTranslations("moment.errors")
  const { showMomentTo } = useMoments()
  const tellNotShared = useTellNotShared()
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState<{ soulId: string; message: string } | null>(null)
  /** The people whose answer was lost: for them alone, "nothing changed" would be a guess. */
  const lostAnswers = useRef(new Set<string>())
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
      if (!next) return
      const asked = `${moment.id} ${next.soulId}`
      setBusy(true)
      setFailed(null)
      try {
        const outcome = await showMomentTo(moment.id, next.connection.id, connections)
        if (outcome === "shared" || outcome === "seen") lostAnswers.current.delete(asked)
        // Never over another sheet: nothing was sent, so the line stays for another press.
        if (outcome === "sheet" && mounted.current && isDialogOpen()) return
        settle(next.soulId)
        if (outcome === "notConnected") toast(t("someoneGone"))
        if (outcome !== "sheet") return
        if (mounted.current) onSheet(next.connection.id)
        else tellNotShared("refused", next.connection.peer.displayName.trim() || t("someone"))
      } catch (err) {
        console.error("[show-to] sharing failed", err)
        // The connections read again drop whoever is gone, and the line with them.
        if (momentErrorKey(err) === "personGone") {
          reload()
          toast.error(t("someoneGone"))
          return
        }
        const failure = showFailureOf(err, lostAnswers.current.has(asked))
        if ("sharing" in failure && failure.sharing === "keptUnchecked") lostAnswers.current.add(asked)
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
