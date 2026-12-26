"use client"

import { useTranslations } from "next-intl"
import { MomentName } from "@/components/pebble/MomentName"
import { useFormatPeekDate } from "@/lib/i18n"
import type { Moment } from "@/lib/types"

/** The kept moment as an object: photo, name, when. No stone: it is a reward. */
export function KeptObject({ moment }: { moment: Moment }) {
  const t = useTranslations("moment.read")
  const formatPeekDate = useFormatPeekDate()
  const photo = moment.instants[0]
  const description = moment.description?.trim()

  return (
    <article className="flex flex-col gap-2 rounded-2xl border border-border bg-card p-3 text-card-foreground shadow-sm">
      {photo && (
        // eslint-disable-next-line @next/next/no-img-element -- signed storage URL, next/image optimization not applicable
        <img src={photo} alt={t("photoAlt")} className="aspect-[4/3] w-full rounded-xl object-cover" />
      )}
      <MomentName as="h2" name={moment.name} className="font-heading text-2xl font-semibold break-words [overflow-wrap:anywhere]" />
      <time dateTime={moment.happened_at} className="text-xs font-medium tracking-wider text-muted-foreground">
        {formatPeekDate(moment.happened_at)}
      </time>
      {!photo && description && (
        <p className="line-clamp-3 text-sm break-words whitespace-pre-wrap [overflow-wrap:anywhere]">{description}</p>
      )}
    </article>
  )
}
