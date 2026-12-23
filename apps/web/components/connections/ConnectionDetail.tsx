"use client"

import Link from "next/link"
import { Loader2 } from "lucide-react"
import type { ReactNode } from "react"
import { useTranslations } from "next-intl"
import { DetailTopBar } from "@/components/layout/DetailTopBar"
import { useConnections } from "@/lib/data/useConnections"
import { useConnectionMoments } from "@/lib/data/useConnectionMoments"
import { PeerGlyphIcon } from "@/components/connections/PeerGlyphIcon"
import { ConnectionMomentItem } from "@/components/connections/ConnectionMomentItem"
import { Button } from "@/components/ui/button"
import { useFormatRelativeTime } from "@/lib/i18n"

type ConnectionDetailProps = {
  connectionId: string
}

/**
 * The connection detail screen (M51): a connection's own header (peer glyph,
 * name, connected date — same projection as `ConnectionRow`) plus the moments
 * they share with the viewer. `useConnections` doubles as the peer lookup (no
 * dedicated single-connection RPC exists), `useConnectionMoments` fetches the
 * shared list; `notFound` from the latter and "missing from the former list"
 * are indistinguishable by design (foreign vs. removed connection id).
 *
 * A detail nested under Connections (#1384, two-area spec D5): its top bar
 * goes back to the list, and carries the peer's name as the title.
 */
export function ConnectionDetail({ connectionId }: ConnectionDetailProps) {
  const t = useTranslations("connections")
  const formatRelative = useFormatRelativeTime()
  const {
    connections,
    loading: connectionsLoading,
    error: connectionsError,
  } = useConnections()
  const {
    moments,
    hasMore,
    loadMore,
    loadingMore,
    moreError,
    notFound: momentsNotFound,
    loading: momentsLoading,
    error: momentsError,
  } = useConnectionMoments(connectionId)

  const loading = connectionsLoading || momentsLoading
  const error = connectionsError ?? momentsError
  const connection = connections.find((c) => c.id === connectionId)
  const notFound = momentsNotFound || (!connectionsLoading && !connectionsError && !connection)

  const frame = (title: string, content: ReactNode) => (
    <>
      <DetailTopBar title={title} backHref="/connections" />
      <div className="mx-auto w-full max-w-2xl px-4 pt-2 pb-12">{content}</div>
    </>
  )

  if (loading) {
    return frame(
      "",
      <div className="flex justify-center py-12" aria-live="polite">
        <Loader2 className="size-5 animate-spin text-muted-foreground" aria-label={t("loading")} />
      </div>,
    )
  }

  if (notFound) {
    return frame(
      t("title"),
      <div className="flex flex-col items-center gap-4 py-12 text-center">
        <p className="text-sm text-muted-foreground">{t("detailNotFound")}</p>
        <Link
          href="/connections"
          className="text-sm font-medium text-primary underline underline-offset-4 hover:text-primary/80 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2"
        >
          {t("backToConnections")}
        </Link>
      </div>,
    )
  }

  if (error || !connection) {
    return frame(
      t("title"),
      <p role="alert" className="py-12 text-center text-sm text-destructive">
        {t("loadError")}
      </p>,
    )
  }

  const name = connection.peer.displayName
  const connectedAgo = formatRelative(connection.connectedAt)

  return frame(
    name,
    <section>

      <header className="mb-8 flex items-center gap-3">
        {connection.peer.glyph ? (
          <span
            aria-hidden
            className="flex size-12 shrink-0 items-center justify-center rounded-lg bg-accent p-2"
          >
            <PeerGlyphIcon glyph={connection.peer.glyph} className="size-full text-foreground" />
          </span>
        ) : (
          <span
            aria-hidden
            className="flex size-12 shrink-0 items-center justify-center rounded-lg bg-accent text-lg font-medium text-muted-foreground"
          >
            {name.charAt(0).toUpperCase() || "?"}
          </span>
        )}
        <div className="min-w-0 flex-1">
          <p className="truncate text-xs text-muted-foreground">
            {t("connectedAgo", { ago: connectedAgo })}
          </p>
        </div>
      </header>

      <h3 className="m3-type-label-large mb-4 px-1 text-m3-primary">{t("sharedTitle")}</h3>
      {moments.length === 0 ? (
        <p className="py-10 text-center text-sm text-muted-foreground">{t("sharedEmpty")}</p>
      ) : (
        <div className="flex flex-col items-stretch gap-3">
          <ul className="flex flex-col gap-3">
            {moments.map((moment) => (
              <ConnectionMomentItem key={moment.id} moment={moment} ownerName={name} />
            ))}
          </ul>
          {moreError ? (
            <p role="alert" className="text-center text-sm text-destructive">
              {t("sharedMoreError")}
            </p>
          ) : null}
          {hasMore ? (
            <Button
              variant="ghost"
              className="m3-type-label-large h-10 self-center rounded-full px-4 text-m3-primary"
              disabled={loadingMore}
              onClick={() => void loadMore()}
            >
              {t("sharedMore")}
            </Button>
          ) : null}
        </div>
      )}
    </section>,
  )
}
