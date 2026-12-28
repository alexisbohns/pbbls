"use client"

import type { ReactNode } from "react"
import { MomentScreenBar } from "@/components/record/keep/MomentScreen"
import { KeepBar } from "@/components/sharing/KeepBar"
import { useSharingChoice, type SharingChoiceControls } from "@/lib/data/useSharingChoice"
import { onlyNamed, type KeptFieldsDraft } from "@/lib/record/kept"
import type { Moment } from "@/lib/types"

type ShowBarProps = {
  moment: Moment
  /** The text on screen, saved or not. */
  draft: Pick<KeptFieldsDraft, "name" | "description">
  note?: ReactNode
  /** A retry of an earlier share is running. */
  blocked: boolean
  busy: boolean
  onShow: (controls: SharingChoiceControls) => void
}

/** Who sees a moment the camera or the microphone already kept: the keep bar, saying "Show to". */
export function ShowBar({ moment, draft, note, blocked, busy, onShow }: ShowBarProps) {
  const controls = useSharingChoice(moment, {
    hasPhoto: moment.snaps.length > 0,
    hasText: Boolean(draft.name.trim() || draft.description.trim()),
    hasVoice: Boolean(moment.voice),
  })
  return (
    <MomentScreenBar>
      <KeepBar
        controls={controls}
        momentId={moment.id}
        // Sorted: a reload brings the same people back in another order.
        noted={[...moment.soul_ids].sort().join()}
        verb="show"
        nameOnly={onlyNamed(draft)}
        blocked={blocked}
        note={note}
        busy={busy}
        onPress={() => onShow(controls)}
      />
    </MomentScreenBar>
  )
}
