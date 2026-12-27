"use client"

import { useId, useState, type ComponentProps } from "react"
import Link from "next/link"
import { ChevronRight, Loader2 } from "lucide-react"
import { CheckCircle, PlusCircle } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { FaceShape } from "@/components/sharing/FaceShape"
import { PersonDrawing } from "@/components/sharing/PersonDrawing"
import { ROW_DISC, ROW_LINK } from "@/components/souls/row-look"
import { Button } from "@/components/ui/button"
import { PickerSheet } from "@/components/ui/PickerSheet"
import { momentErrorKey } from "@/lib/data/moment-write-error"
import { useSouls } from "@/lib/data/useSouls"
import { useLinkFailure } from "@/lib/hooks/useLinkFailure"
import { useFormatDate } from "@/lib/i18n"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { linkedElsewhere, matchingConnection } from "@/lib/sharing/proposals"
import { sinceOptions } from "@/lib/sharing/since"
import type { Connection, Soul } from "@/lib/types"
import { cn } from "@/lib/utils"

type ConnectionLinkSheetProps = {
  soul: Soul
  connections: readonly Connection[]
  open: boolean
  onOpenChange: (open: boolean) => void
  /** A connection was gone: the list is to be read again. */
  onStale: () => void
  finalFocus?: ComponentProps<typeof PickerSheet>["finalFocus"]
}

/** Which connection this person is (F16): one is picked, and nothing is written before Link. */
export function ConnectionLinkSheet({ soul, connections, open, onOpenChange, onStale, finalFocus }: ConnectionLinkSheetProps) {
  const t = useTranslations("souls.link")
  const tSharing = useTranslations("sharing")
  const tCommon = useTranslations("common")
  const formatDate = useFormatDate()
  const linkFailure = useLinkFailure()
  const { souls, linkSoul } = useSouls()
  const group = useId()

  const [wasOpen, setWasOpen] = useState(false)
  const [pickedId, setPickedId] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  // Each opening starts on the connection with the same name, if there is one.
  if (open !== wasOpen) {
    setWasOpen(open)
    if (open) {
      setPickedId(matchingConnection(soul.name, connections, souls)?.id ?? null)
      setError(null)
    }
  }

  const rows = connections.map((connection) => ({ connection, other: linkedElsewhere(connection.id, soul.id, souls) }))
  const picked = rows.find((row) => row.connection.id === pickedId && !row.other)?.connection

  const handleLink = async () => {
    if (!picked || saving) return
    setSaving(true)
    setError(null)
    try {
      await linkSoul(soul.id, picked.id)
      onOpenChange(false)
    } catch (err) {
      console.error("[souls] linking failed", err)
      setError(linkFailure(err))
      if (momentErrorKey(err) === "personGone") onStale()
    } finally {
      setSaving(false)
    }
  }

  return (
    <PickerSheet
      title={t("title")}
      closeLabel={tCommon("close")}
      open={open}
      onOpenChange={(next) => !saving && onOpenChange(next)}
      finalFocus={finalFocus}
      footer={
        <div className="-mx-4 -mb-4 flex flex-col gap-3 border-t border-border bg-surface px-4 pt-3.5 pb-[calc(1.75rem+var(--safe-area-bottom))] md:-mx-6 md:-mb-6 md:px-6">
          {error && (
            <p role="alert" className="rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
              {error}
            </p>
          )}
          <p className="text-center text-sm break-words text-muted-foreground">{t("note", { name: soul.name })}</p>
          <Button
            onClick={() => void handleLink()}
            disabled={saving || !picked}
            className="h-13 w-full rounded-full text-base font-semibold disabled:bg-muted disabled:text-muted-foreground"
          >
            {saving && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
            {t("confirm")}
          </Button>
        </div>
      }
    >
      <h3 id={group} className="mb-4 font-heading text-[1.75rem] leading-tight font-semibold text-balance break-words">
        {t("heading", { name: soul.name })}
      </h3>
      <div role="radiogroup" aria-labelledby={group} className="overflow-hidden rounded-2xl bg-surface">
        {rows.map(({ connection, other }) => {
          const checked = connection.id === picked?.id
          return (
            <label
              key={connection.id}
              className={cn(
                "group flex min-h-15.5 items-center gap-3.5 pl-4 has-focus-visible:ring-2 has-focus-visible:ring-ring has-focus-visible:ring-inset",
                other || saving ? "cursor-default" : "cursor-pointer hover:bg-muted/70",
              )}
            >
              <input
                type="radio"
                name={group}
                checked={checked}
                disabled={saving || other !== null}
                onChange={() => setPickedId(connection.id)}
                className="sr-only"
              />
              <span className={cn("w-10.5 shrink-0", other && "opacity-60")}>
                <FaceShape shape="gens" tone="open">
                  <PersonDrawing connection={connection} />
                </FaceShape>
              </span>
              <span className="flex min-w-0 flex-1 items-center gap-2 self-stretch border-b border-border py-2 pr-4 group-last:border-b-0">
                <span className={cn("min-w-0 flex-1", other && "opacity-60")}>
                  <span className="block break-words">{connection.peer.displayName.trim() || tSharing("someone")}</span>
                  <span className="block text-sm break-words text-muted-foreground">
                    {other
                      ? t("taken", { name: other.name })
                      : t("since", { date: formatDate(connection.connectedAt, sinceOptions(connection.connectedAt, new Date())) })}
                  </span>
                </span>
                {checked && <CheckCircle className={cn(PBBLS_ICON_SIZE.toolbar, "shrink-0 text-primary")} />}
              </span>
            </label>
          )
        })}
      </div>
      <Link
        href="/connections"
        aria-disabled={saving || undefined}
        onClick={(event) => saving && event.preventDefault()}
        className={cn(ROW_LINK, "my-4")}
      >
        <span className={ROW_DISC}>
          <PlusCircle className={PBBLS_ICON_SIZE.row} aria-hidden />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block font-semibold">{t("invite")}</span>
          <span className="block text-sm text-muted-foreground">{t("inviteDetail")}</span>
        </span>
        <ChevronRight className="size-5 shrink-0 text-muted-foreground" aria-hidden />
      </Link>
    </PickerSheet>
  )
}
