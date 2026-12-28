"use client"

import { ChevronRight } from "lucide-react"
import { Microphone, People, Sparkles } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import type { KeptDoor } from "@/lib/record/kept"
import { cn } from "@/lib/utils"

type KeptDoorsProps = {
  doors: readonly KeptDoor[]
  onPick: (door: KeptDoor) => void
}

/** What can still be added to a kept moment (F4). None is required. */
export function KeptDoors({ doors, onPick }: KeptDoorsProps) {
  const t = useTranslations("record.kept")
  const tPeople = useTranslations("moment.people")
  const tRead = useTranslations("moment.read")
  const tVoice = useTranslations("voice.recorder")
  if (doors.length === 0) return null

  const copy = {
    people: { Icon: People, title: tPeople("ask"), detail: t("peopleDetail") },
    pebble: { Icon: Sparkles, title: tRead("makeItAPebble"), detail: t("pebbleDetail") },
    voice: { Icon: Microphone, title: tVoice("add"), detail: t("voiceDetail") },
  }

  return (
    <div className="flex flex-col gap-2">
      <h2 className="text-lg font-semibold">{t("more")}</h2>
      <ul className="flex flex-col gap-2">
        {doors.map((door) => {
          const { Icon, title, detail } = copy[door]
          return (
            <li key={door}>
              <button
                type="button"
                onClick={() => onPick(door)}
                className="flex min-h-16 w-full cursor-pointer items-center gap-3 rounded-xl bg-surface px-3 py-2.5 text-left text-foreground transition-colors outline-none hover:bg-muted/70 focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none"
              >
                <span aria-hidden className="grid size-11 shrink-0 place-items-center rounded-full bg-primary/10 text-primary">
                  <Icon className={cn(PBBLS_ICON_SIZE.inline)} />
                </span>
                <span className="flex min-w-0 flex-1 flex-col break-words">
                  <span className="text-sm font-semibold">{title}</span>
                  <span className="text-xs text-muted-foreground">{detail}</span>
                </span>
                <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
              </button>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
