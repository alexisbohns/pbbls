"use client"

import { useState } from "react"
import { useTranslations } from "next-intl"
import type { ConnectionMoment, SharedPhoto } from "@/lib/types"
import { useFormatDate } from "@/lib/i18n"
import { ReportButton } from "@/components/report/ReportButton"
import { BlankStone } from "@/components/pebble/BlankStone"

type ConnectionMomentItemProps = {
  moment: ConnectionMoment
  /** The connection's name: a photo is signed only when someone else took it. */
  ownerName: string
}

/**
 * One moment a connection shares (#1850): its photos or a neutral stone, name,
 * date and description. What it meant to them (emotion, valence, glyph) is
 * never here, the projection does not return it. The description is shown
 * whole: there is no other page to read it on.
 */
export function ConnectionMomentItem({ moment, ownerName }: ConnectionMomentItemProps) {
  const t = useTranslations("connections")
  const formatDate = useFormatDate()
  const date = formatDate(moment.happened_at, { dateStyle: "medium" })
  const [failed, setFailed] = useState<readonly string[]>([])
  const [lead, ...others] = moment.photos.filter((p) => p.url && !failed.includes(p.id))

  const figure = (photo: SharedPhoto) => (
    <figure className="flex w-20 shrink-0 flex-col gap-1">
      {/* eslint-disable-next-line @next/next/no-img-element -- signed storage URL, next/image optimization not applicable */}
      <img
        src={photo.url ?? undefined}
        alt={t("sharedPhotoAlt")}
        onError={() => setFailed((ids) => [...ids, photo.id])}
        className="size-20 rounded-lg object-cover"
      />
      {photo.authorName && photo.authorName !== ownerName ? (
        <figcaption className="text-xs break-words text-muted-foreground">
          {t("sharedPhotoBy", { name: photo.authorName })}
        </figcaption>
      ) : null}
    </figure>
  )

  return (
    <li className="flex items-start gap-4 rounded-xl border border-muted p-3 dark:border-accent">
      {lead ? (
        figure(lead)
      ) : (
        // Decorative here: BlankStone's own label says "not a pebble yet",
        // which the viewer must not be told about someone else's moment.
        <span aria-hidden className="size-20 shrink-0">
          <BlankStone className="size-full" />
        </span>
      )}
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        {moment.name ? <h4 className="text-sm font-medium break-words text-foreground">{moment.name}</h4> : null}
        <p className="text-xs text-muted-foreground">
          <time dateTime={moment.happened_at}>{date}</time>
          {moment.sharedWithYou ? (
            <>
              <span aria-hidden> · </span>
              {t("sharedWithYou")}
            </>
          ) : null}
        </p>
        {moment.description ? (
          <p className="text-sm leading-relaxed break-words whitespace-pre-line text-foreground">{moment.description}</p>
        ) : null}
        {others.length > 0 ? (
          <ul className="mt-2 flex flex-wrap gap-2">
            {others.map((photo) => (
              <li key={photo.id}>{figure(photo)}</li>
            ))}
          </ul>
        ) : null}
      </div>
      <ReportButton target={{ kind: "moment", id: moment.id }} name={moment.name ?? date} />
    </li>
  )
}
