"use client"

import type { ReactNode } from "react"
import { MomentScreenBar } from "@/components/record/keep/MomentScreen"
import { KeepBar } from "@/components/sharing/KeepBar"
import { useSharingChoice, type SharingChoiceControls } from "@/lib/data/useSharingChoice"
import type { Moment } from "@/lib/types"

type ShowBarProps = {
  moment: Moment
  /** Of the text on screen, saved or not. */
  hasText: boolean
  note?: ReactNode
  /** A retry of an earlier share is running. */
  blocked: boolean
  busy: boolean
  onShow: (controls: SharingChoiceControls) => void
}

/** Who sees a moment the camera already kept: the keep bar, saying "Show to". */
export function ShowBar({ moment, hasText, note, blocked, busy, onShow }: ShowBarProps) {
  const controls = useSharingChoice(moment, { hasPhoto: moment.snaps.length > 0, hasText })
  return (
    <MomentScreenBar>
      <KeepBar
        controls={controls}
        momentId={moment.id}
        // Sorted: a reload brings the same people back in another order.
        noted={[...moment.soul_ids].sort().join()}
        verb="show"
        blocked={blocked}
        note={note}
        busy={busy}
        onPress={() => onShow(controls)}
      />
    </MomentScreenBar>
  )
}
