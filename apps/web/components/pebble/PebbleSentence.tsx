"use client"

import type { Dispatch } from "react"
import { Dialog } from "@base-ui/react/dialog"
import { useTranslations } from "next-intl"
import { mainClass } from "@/components/layout/main-class"
import { PeopleFaces } from "@/components/moment/PeopleFaces"
import { MOMENT_SCREEN, MOMENT_SCREEN_PINNED } from "@/components/record/keep/MomentScreen"
import { Sentence } from "@/components/record/sentence/Sentence"
import { routeShell } from "@/lib/config/app-routes"
import { momentDisplayName } from "@/lib/data/moment-row"
import type { SentenceAction, SentenceQuestion, SentenceState } from "@/lib/record/sentence"
import type { Moment } from "@/lib/types"
import { cn } from "@/lib/utils"

type PebbleSentenceProps = {
  moment: Moment
  open: boolean
  openedAt: SentenceQuestion
  state: SentenceState
  dispatch: Dispatch<SentenceAction>
  busy: boolean
  error: string | null
  onBack: () => void
  onClose: () => void
  onSave: () => void
  /** What takes the focus once closed. */
  finalFocus: () => HTMLElement | null
}

/** The sentence over Edit pebble (spec F24): a whole screen, laid out like the record pages it comes from. */
export function PebbleSentence({
  moment,
  open,
  openedAt,
  state,
  dispatch,
  busy,
  error,
  onBack,
  onClose,
  onSave,
  finalFocus,
}: PebbleSentenceProps) {
  const t = useTranslations("moment.editPebble")
  const tEdit = useTranslations("pebble.edit")
  return (
    <Dialog.Root open={open}>
      <Dialog.Portal>
        <Dialog.Popup
          aria-label={t("title")}
          // The question takes it.
          initialFocus={false}
          finalFocus={finalFocus}
          // A list, or its search, answers Escape itself.
          onKeyDown={(event) => {
            if (event.key === "Escape" && state.list === null) onBack()
          }}
          className={cn(mainClass(routeShell("/record"), false), "fixed inset-0 z-[60] bg-background font-sans outline-none")}
        >
          <div className={cn(MOMENT_SCREEN, MOMENT_SCREEN_PINNED)}>
            <Sentence
              state={state}
              dispatch={dispatch}
              openedAt={openedAt}
              withPeople={moment.soul_ids.length > 0}
              name={momentDisplayName(moment.name)}
              faces={<PeopleFaces soulIds={moment.soul_ids} />}
              onBack={onBack}
              onClose={onClose}
              end={{ label: tEdit("save"), busy, error, onPress: onSave }}
            />
          </div>
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  )
}
