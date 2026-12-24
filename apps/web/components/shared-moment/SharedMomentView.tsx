"use client"

import Link from "next/link"
import { useTranslations } from "next-intl"
import type { LinkedMoment } from "@/lib/types"
import { SharedMomentPhoto } from "@/components/shared-moment/SharedMomentPhoto"
import { PublicReportLink } from "@/components/report/PublicReportLink"
import { useMoments } from "@/lib/data/useMoments"
import { useFormatDate } from "@/lib/i18n"

type SharedMomentViewProps = {
  moment: LinkedMoment
}

/**
 * The /p/[id] public share page body. Anonymous-friendly: renders only the
 * `get_shared_moment` projection (photos the owner shares, name, date,
 * description) plus a "made with Pebbles" CTA back to the landing page. No
 * stone and no emotion: what the moment meant stays with its owner (#1850).
 * Deliberately owner-less: a photo is served without its owner's id (#1849).
 */
export function SharedMomentView({ moment }: SharedMomentViewProps) {
  const t = useTranslations("sharedMoment")
  const formatDate = useFormatDate()
  const { moments } = useMoments()
  const isMine = moments.some((m) => m.id === moment.id)

  return (
    <div className="mx-auto flex min-h-full w-full max-w-md flex-col px-4 pt-10 md:px-6 md:pt-14">
      <section className="flex flex-col items-center gap-8 text-center">
        {moment.name ? (
          <span className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
            {t("overline")}
          </span>
        ) : null}

        {moment.photoIds.map((id) => (
          <SharedMomentPhoto key={id} momentId={moment.id} photoId={id} />
        ))}

        <div className="flex max-w-full flex-col items-center gap-3">
          <h1 className="max-w-full font-script text-[41px] leading-none tracking-[-0.05em] break-words text-foreground">
            {moment.name ?? t("overline")}
          </h1>
          <time dateTime={moment.happened_at} className="text-sm font-medium text-muted-foreground">
            {formatDate(moment.happened_at, { dateStyle: "medium" })}
          </time>
        </div>

        {moment.description ? (
          <p className="max-w-prose text-sm leading-relaxed break-words whitespace-pre-line text-foreground">
            {moment.description}
          </p>
        ) : null}
      </section>

      <footer className="mt-auto flex flex-col items-center gap-2 py-10">
        <Link
          href="/"
          className="text-sm font-medium text-muted-foreground transition-colors hover:text-foreground"
        >
          {t("madeWith")}
        </Link>
        {!isMine && <PublicReportLink target={{ kind: "moment", id: moment.id }} path={`/p/${moment.id}`} />}
      </footer>
    </div>
  )
}
