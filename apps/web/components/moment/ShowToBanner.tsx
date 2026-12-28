"use client"

import { useEffect, useRef } from "react"
import { useTranslations } from "next-intl"
import { AskCard } from "@/components/moment/AskCard"
import { FaceShape } from "@/components/sharing/FaceShape"
import { PersonDrawing } from "@/components/sharing/PersonDrawing"
import type { NextProposal } from "@/lib/data/useShowProposals"
import { focusIfLost } from "@/lib/record/lost-focus"
import { cn } from "@/lib/utils"

type ShowToBannerProps = {
  /** Null while there is nobody to ask about, or no room for it (a sheet, the keyboard). */
  proposal: NextProposal | null
  busy: boolean
  error?: string | null
  onShow: () => void
  onNo: () => void
  /** What takes the focus when the line goes with it. */
  focusAfter: () => HTMLElement | null | undefined
  className?: string
}

/**
 * "Show this moment to Tom too?" (F15), at the bottom of the page. The last
 * child of the page's column: it stays in sight while the page scrolls, and
 * ends below its last content rather than over it.
 */
export function ShowToBanner({ proposal, busy, error, onShow, onNo, focusAfter, className }: ShowToBannerProps) {
  const t = useTranslations("sharing")
  const asked = proposal?.soulId ?? null

  const before = useRef(asked)
  const target = useRef(focusAfter)
  useEffect(() => {
    target.current = focusAfter
  })
  useEffect(() => {
    if (before.current !== null && before.current !== asked) focusIfLost(document, target.current())
    before.current = asked
  }, [asked])

  return (
    <div
      className={cn(
        // Empty, it leaves the column, which would keep a gap for it.
        !proposal && "absolute",
        proposal &&
          "sticky bottom-0 z-10 mt-auto rounded-t-3xl border-t border-border bg-card px-4 pt-4 pb-[calc(1rem+var(--safe-area-bottom))] shadow-[0_-4px_24px_rgb(0_0_0/0.08)] m3:bg-m3-surface-container-lowest dark:m3:bg-m3-surface-container",
        proposal && className,
      )}
    >
      <div className="mx-auto max-w-lg">
        <AskCard
          ask={
            proposal && {
              id: proposal.soulId,
              drawing: (
                <FaceShape shape="gens" tone="open" size="line">
                  <PersonDrawing connection={proposal.connection} />
                </FaceShape>
              ),
              title: t("showTo.ask", { name: proposal.connection.peer.displayName.trim() || t("someone") }),
              error,
              yes: t("showTo.yes"),
              no: t("showTo.no"),
              busy,
              onYes: onShow,
              onNo,
            }
          }
        />
      </div>
    </div>
  )
}
