"use client"

import { Loader2 } from "lucide-react"
import { useTranslations } from "next-intl"
import { PeerGlyphIcon } from "@/components/connections/PeerGlyphIcon"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import type { SharingChoiceControls } from "@/lib/data/useSharingChoice"

type PeoplePickerProps = {
  people: SharingChoiceControls["people"]
  selectedIds: readonly string[]
  disabled?: boolean
  onToggle: (connectionId: string) => void
}

/** The caller's connections, any number of them picked, under "Some people". */
export function PeoplePicker({ people, selectedIds, disabled, onToggle }: PeoplePickerProps) {
  const t = useTranslations("sharing")
  const tConnections = useTranslations("connections")
  const tCommon = useTranslations("common")

  if (people.loading) {
    return <Loader2 className="mx-auto size-5 animate-spin text-muted-foreground" aria-label={tConnections("loading")} />
  }
  if (people.failed) {
    return (
      <div role="alert" className="flex flex-col items-center gap-2 text-center text-sm text-muted-foreground">
        {tConnections("loadError")}
        <Button type="button" variant="outline" size="sm" onClick={people.retry}>
          {tCommon("retry")}
        </Button>
      </div>
    )
  }
  if (people.connections.length === 0) {
    return <p className="text-center text-sm text-muted-foreground">{tConnections("empty")}</p>
  }

  return (
    <ul aria-label={t("level.people")} className="flex max-h-72 flex-col gap-1 overflow-y-auto rounded-xl border border-border p-1">
      {people.connections.map(({ id, peer }) => (
        <li key={id}>
          <label className="flex min-h-11 cursor-pointer items-center gap-3 rounded-lg px-2 py-1.5 text-sm transition-colors hover:bg-muted motion-reduce:transition-none">
            <Checkbox checked={selectedIds.includes(id)} disabled={disabled} onCheckedChange={() => onToggle(id)} />
            {peer.glyph && (
              <span aria-hidden className="grid size-7 shrink-0 place-items-center rounded-md bg-accent p-1">
                <PeerGlyphIcon glyph={peer.glyph} className="size-full text-foreground" />
              </span>
            )}
            <span className="min-w-0 break-words">{peer.displayName.trim() || t("someone")}</span>
          </label>
        </li>
      ))}
    </ul>
  )
}
