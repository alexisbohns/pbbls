"use client"

import { useTranslations } from "next-intl"
import { BlankStone } from "@/components/pebble/BlankStone"
import { StonePicture } from "@/components/stones/StonePicture"
import { StoneSilhouette } from "@/components/stones/StoneSilhouette"
import { EMOTIONS } from "@/lib/config/emotions"
import { momentDisplayName } from "@/lib/data/moment-row"
import { useEmotionPalettes } from "@/lib/data/useEmotionPalettes"
import { useEmotionLocalized } from "@/lib/i18n"
import { pebbleInputs, type StonePebble } from "@/lib/stones/pebble-inputs"
import type { Moment } from "@/lib/types"
import { cn } from "@/lib/utils"

export type MomentStoneProps = {
  moment: Pick<Moment, "name"> & { pebble: StonePebble | null }
  /** The side of its square box, in CSS pixels: the stone's longest side. */
  displayed: number
  /** The words around already say which pebble it is. */
  decorative?: boolean
  /** Its light follows the pointer: only for a stone shown alone. */
  lit?: boolean
  className?: string
}

/**
 * A moment's stone, (#1887): its pebble as the engine draws it, or the
 * grey outline while it is not a pebble yet (R4). Lists, cards, the
 * Path and the edit preview; shown alone, it is an `OpenedStone`.
 */
export function MomentStone({ moment, displayed, decorative = false, lit, className }: MomentStoneProps) {
  const { pebble } = moment
  const { paletteByEmotionId, loading } = useEmotionPalettes()
  const t = useTranslations("pebble")
  const tCommon = useTranslations("common")
  const tMoment = useTranslations("moment")
  const emotion = EMOTIONS.find((e) => e.id === pebble?.emotion_id)
  const { name: emotionName } = useEmotionLocalized(emotion ?? { slug: "", name: tCommon("unknown"), label: "" })

  if (!pebble) {
    return (
      <span aria-hidden={decorative || undefined} className={cn("block flex-none", className)} style={{ width: displayed, height: displayed }}>
        <BlankStone className="size-full" />
      </span>
    )
  }

  const inputs = pebbleInputs(pebble, paletteByEmotionId, displayed)
  // The matter follows the emotion's family: drawn before it is known, the
  // stone would be a grey one, kept for nothing.
  if (loading) {
    return (
      <span aria-hidden className={cn("relative block flex-none", className)} style={{ width: displayed, height: displayed }}>
        <StoneSilhouette inputs={inputs} />
      </span>
    )
  }
  const label = t("visualAria", {
    name: momentDisplayName(moment.name) ?? tMoment("untitled"),
    emotion: emotionName,
    intensity: pebble.intensity,
  })
  return <StonePicture inputs={inputs} label={decorative ? undefined : label} lit={lit} className={className} />
}
