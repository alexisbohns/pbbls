"use client"

import { useState, type ReactNode } from "react"
import { Lock } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import type { Collection, Mark, Moment, Soul } from "@/lib/types"
import { momentDisplayName } from "@/lib/data/moment-row"
import { useFormatPeekDate } from "@/lib/i18n"
import { useAuth } from "@/lib/data/auth-context"
import { peopleOf } from "@/lib/data/moment-people"
import { useHasCompleteDraft } from "@/lib/hooks/useCompleteAutosave"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { Button } from "@/components/ui/button"
import { SharingRow } from "@/components/sharing/SharingRow"
import { SharingSheet } from "@/components/sharing/SharingSheet"
import { PeopleRow } from "@/components/moment/PeopleRow"
import { PeopleSheet } from "@/components/moment/PeopleSheet"
import { MomentDeleteDialog } from "@/components/pebble/MomentDeleteDialog"
import { MomentName } from "@/components/pebble/MomentName"
import { MomentReadTiles } from "@/components/pebble/MomentReadTiles"
import { MomentReadToolbar } from "@/components/pebble/MomentReadToolbar"
import { VoiceRow } from "@/components/moment/VoiceRow"
import { DetailTopBar } from "@/components/layout/DetailTopBar"
import { PebbleDetailSoulsGrid } from "@/components/pebble/PebbleDetailSoulsGrid"
import { OpenedStone } from "@/components/pebble/stone/OpenedStone"

/** The stone's longest side, in CSS pixels. */
const STONE_SIDE = 100

type MomentReadProps = {
  moment: Moment
  souls: Soul[]
  collections: Collection[]
  marks: Mark[]
  /** Leaves to another screen (an edit flow, Complete). */
  onNavigate: (href: string) => void
  /** The moment was deleted: the detail closes. */
  onDeleted: () => void
}

/**
 * The read page of a moment (#1050, R7, PD-W2), on `/pebble/[id]`: a detail
 * over the whole right area from 1024 px, the overlay below (#1384, two-area
 * spec D5). Its actions sit on the detail's top bar, whose title names it for
 * assistive tech while the name shows large here. Read-only: every edit goes
 * through Edit moment or Edit pebble, except who was there and who can see it,
 * each asked on its own row.
 * A moment carrying the caller's pebble shows its tiles; a bare one shows a
 * blank stone and "Make it a pebble". Both show who was there and say who can
 * see them, below the description, which is part of what is shared (#1850).
 */
export function MomentRead({
  moment,
  souls,
  collections,
  marks,
  onNavigate,
  onDeleted,
}: MomentReadProps) {
  const t = useTranslations("moment.read")
  const tMoment = useTranslations("moment")
  const tSharing = useTranslations("sharing")
  const formatPeekDate = useFormatPeekDate()
  const [deleteOpen, setDeleteOpen] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [sharingOpen, setSharingOpen] = useState(false)

  const { user } = useAuth()
  const started = useHasCompleteDraft(user?.id ?? null, moment.id)

  const pebble = moment.pebble
  const photo = moment.instants[0]
  const description = moment.description?.trim()
  const [peopleOpen, setPeopleOpen] = useState(false)
  const matchedSouls = peopleOf(moment.soul_ids, souls)

  const stone = (className: string): ReactNode => <OpenedStone moment={moment} displayed={STONE_SIDE} className={className} />

  const { sharing } = moment
  const isShared = sharing !== null && sharing.level !== "secret"

  return (
    <>
      <DetailTopBar
        quietTitle
        title={momentDisplayName(moment.name) ?? tMoment("untitled")}
        actions={
          <MomentReadToolbar
            moment={moment}
            busy={deleting}
            onEditMoment={() => onNavigate(`/pebble/${moment.id}/edit`)}
            onEditPebble={() => onNavigate(`/pebble/${moment.id}/edit-pebble`)}
            onSharing={() => setSharingOpen(true)}
            onDelete={() => setDeleteOpen(true)}
          />
        }
      />
    <article className="mx-auto w-full max-w-2xl px-5 pb-16">

      <div className="mt-8 mb-4">
        {photo ? (
          <div className="relative mx-auto w-[240px]">
            {/* eslint-disable-next-line @next/next/no-img-element -- signed storage URL, next/image optimization not applicable */}
            <img src={photo} alt={t("photoAlt")} className="aspect-square w-full scale-90 -rotate-4 rounded-2xl object-cover" />
            {stone("absolute -right-4 -top-4 rotate-7")}
            {isShared && !sharing.photosShared && (
              <span className="absolute bottom-2 left-2 grid size-8 place-items-center rounded-full bg-background text-foreground shadow-sm">
                <Lock className={PBBLS_ICON_SIZE.inline} />
                <span className="sr-only">{tSharing("photoStaysPrivate")}</span>
              </span>
            )}
          </div>
        ) : (
          stone("mx-auto")
        )}
      </div>

      {/* The top bar's h2 names the pebble; the name shows here, large. */}
      <div aria-hidden="true">
        <MomentName as="p" name={moment.name} className="block text-center font-heading text-2xl font-semibold text-m3-on-surface" />
      </div>

      <p className="mt-2 text-center text-xs font-medium uppercase tracking-wider text-muted-foreground">
        <time dateTime={moment.happened_at}>{formatPeekDate(moment.happened_at)}</time>
      </p>

      {pebble ? (
        <div className="mt-6">
          <MomentReadTiles pebble={pebble} collections={collections} />
        </div>
      ) : (
        <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
          {started && <p className="text-sm text-muted-foreground">{t("started")}</p>}
          <Button onClick={() => onNavigate(`/record/complete/${moment.id}`)}>{t("makeItAPebble")}</Button>
        </div>
      )}

      {description && (
        <p className="mt-6 whitespace-pre-wrap text-base leading-[1.4] text-foreground">{description}</p>
      )}

      {moment.voice && (
        <div className="mt-6">
          {/* Keyed by the recording: its player never carries over to another. */}
          <VoiceRow key={moment.voice.id} moment={moment} />
        </div>
      )}

      {sharing && (
        <div className="mt-6">
          <SharingRow sharing={sharing} onOpen={() => setSharingOpen(true)} />
        </div>
      )}

      <div className="mt-6 flex flex-col gap-3">
        <PeopleRow moment={moment} onOpen={() => setPeopleOpen(true)} />
        <PebbleDetailSoulsGrid souls={matchedSouls} marks={marks} />
      </div>

      <SharingSheet moment={moment} open={sharingOpen} onOpenChange={setSharingOpen} />

      {/* Keyed: a choice staged for one moment is never saved on another. */}
      <PeopleSheet key={moment.id} moment={moment} open={peopleOpen} onOpenChange={setPeopleOpen} />

      <MomentDeleteDialog
        moment={moment}
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        onDeleted={onDeleted}
        onPendingChange={setDeleting}
      />
    </article>
    </>
  )
}
