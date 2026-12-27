"use client"

import { useEffect, useRef, useState } from "react"
import { ChevronRight, Loader2 } from "lucide-react"
import { Link } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { ConnectionLinkSheet } from "@/components/souls/ConnectionLinkSheet"
import { ROW_DISC, ROW_LINK } from "@/components/souls/row-look"
import { Button } from "@/components/ui/button"
import { useConnections } from "@/lib/data/useConnections"
import { useSouls } from "@/lib/data/useSouls"
import { useLinkDeclines } from "@/lib/hooks/useLinkDeclines"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { focusIfLost } from "@/lib/record/lost-focus"
import { linkedConnection } from "@/lib/sharing/proposals"
import type { Soul } from "@/lib/types"
import { cn } from "@/lib/utils"

/**
 * Which connection this person is (F16), on their page: the question, or the
 * link and its undo. Private to the owner, and nothing is shared from here.
 * Without connections, or until they are read, there is nothing to say.
 */
export function SoulConnectionRow({ soul }: { soul: Soul }) {
  const t = useTranslations("souls.link")
  const tSharing = useTranslations("sharing")
  const { connections, loaded, error, reload } = useConnections()
  const { linkSoul } = useSouls()
  const { decline } = useLinkDeclines()
  const [open, setOpen] = useState(false)
  const [undoing, setUndoing] = useState(false)
  const [failed, setFailed] = useState(false)
  const busy = useRef(false)

  const connection = linkedConnection(soul, connections)
  const connectionId = connection?.id ?? null

  // Undo goes with the link, and the question with its answer: the button in its place takes the focus.
  const row = useRef<HTMLDivElement>(null)
  const button = () => row.current?.querySelector<HTMLElement>("button")
  const before = useRef(connectionId)
  useEffect(() => {
    if (before.current !== connectionId && !open) focusIfLost(document, row.current?.querySelector("button"))
    before.current = connectionId
  }, [connectionId, open])

  const handleUndo = async () => {
    if (!connection || busy.current) return
    busy.current = true
    setUndoing(true)
    setFailed(false)
    try {
      await linkSoul(soul.id, null)
      // Noting them must not ask again about what was just undone.
      decline(soul.id, connection.id)
    } catch (err) {
      console.error("[souls] undoing the link failed", err)
      setFailed(true)
    } finally {
      busy.current = false
      setUndoing(false)
    }
  }

  const name = connection?.peer.displayName.trim() || tSharing("someone")

  return (
    <>
      {loaded && !error && connections.length > 0 && (
        <div ref={row} className="mb-6 flex flex-col gap-4">
          {connection ? (
            <>
              <div className="flex min-h-14 items-center gap-3 rounded-2xl bg-surface py-1.5 pr-1.5 pl-4">
                <Link className={cn(PBBLS_ICON_SIZE.toolbar, "shrink-0 text-primary")} />
                <p className="min-w-0 flex-1 break-words">
                  {t.rich("linked", { name, b: (chunks) => <b className="font-semibold">{chunks}</b> })}
                </p>
                <Button
                  variant="ghost"
                  aria-label={t("undoAria", { name })}
                  aria-disabled={undoing || undefined}
                  onClick={() => void handleUndo()}
                  className="h-11 shrink-0 rounded-full px-3 font-semibold text-primary hover:text-primary aria-disabled:cursor-default aria-disabled:opacity-60"
                >
                  {undoing && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
                  {t("undo")}
                </Button>
              </div>
              {failed && (
                <p role="alert" className="rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
                  {t("undoFailed")}
                </p>
              )}
              <p className="text-center font-heading text-lg leading-snug text-balance break-words">
                {t("explain", { name: soul.name })}
              </p>
            </>
          ) : (
            <button type="button" aria-haspopup="dialog" onClick={() => setOpen(true)} className={ROW_LINK}>
              <span className={ROW_DISC}>
                <Link className={PBBLS_ICON_SIZE.row} />
              </span>
              <span className="min-w-0 flex-1">
                <span className="block font-semibold break-words">{t("ask", { name: soul.name })}</span>
                <span className="block text-sm text-muted-foreground">{t("askDetail")}</span>
              </span>
              <ChevronRight className="size-5 shrink-0 text-muted-foreground" aria-hidden />
            </button>
          )}
        </div>
      )}
      {/* Outside the row, which leaves when the list cannot be read again: what failed is said in the sheet. */}
      <ConnectionLinkSheet
        soul={soul}
        connections={connections}
        open={open}
        onOpenChange={setOpen}
        onStale={reload}
        finalFocus={() => button() ?? true}
      />
    </>
  )
}
