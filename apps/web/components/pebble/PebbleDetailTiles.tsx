"use client"

import type { ReactNode } from "react"
import { Collection as CollectionIcon } from "@pbbls/icons"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { useTranslations } from "next-intl"
import type { Collection } from "@/lib/types"
import { SelectableItem } from "@/components/ui/SelectableItem"
import {
  Popover,
  PopoverTrigger,
  PopoverContent,
} from "@/components/ui/popover"
import { cn } from "@/lib/utils"
import { singleSelect } from "@/lib/data/moment-edit"

// The collection's vertical tile on Edit pebble. Icon on top, label below —
// matches the design in issue #391.
//
// `unset` switches to the Edit-mode empty state from issue #481:
// dashed border + faded, no surface fill. Used when `editing` is true and
// the underlying value is empty.
function TileTrigger({
  icon,
  label,
  ariaLabel,
  unset,
  className,
}: {
  icon: ReactNode
  label: string
  ariaLabel: string
  unset?: boolean
  className?: string
}) {
  return (
    <PopoverTrigger
      className={cn(
        "flex flex-col items-center justify-center gap-2 rounded-2xl px-3 py-4 transition-colors",
        "active:scale-[0.98] outline-none focus-visible:ring-2 focus-visible:ring-ring",
        unset
          ? "border-2 border-dashed border-muted-foreground/30 opacity-60 hover:opacity-100"
          : "bg-surface hover:bg-muted/70",
        className,
      )}
      aria-label={ariaLabel}
    >
      <span className="text-primary" aria-hidden>
        {icon}
      </span>
      <span className="text-sm font-medium text-foreground line-clamp-1">
        {label}
      </span>
    </PopoverTrigger>
  )
}

type CollectionTileProps = {
  value: string[]
  onChange: (ids: string[]) => void
  collections: Collection[]
  editing?: boolean
  /**
   * Zero or one collection (R13, PD-W11): a pick yields `[id]`, collapsing a
   * legacy multi-set; picking the selected one, or the "None" row, yields `[]`.
   */
  single?: boolean
  className?: string
}

export function CollectionTile({
  value,
  onChange,
  collections,
  editing,
  single,
  className,
}: CollectionTileProps) {
  const t = useTranslations("record.collection")
  const tEdit = useTranslations("moment.editPebble")
  const selected = collections.filter((c) => value.includes(c.id))
  const selectedNames = selected.map((c) => c.name)

  const tileLabel =
    selected.length === 0
      ? t("label")
      : selected.length === 1
        ? selectedNames[0]
        : selectedNames.join(", ")

  const toggle = (id: string) => {
    if (single) {
      onChange(singleSelect(value, id))
      return
    }
    onChange(value.includes(id) ? value.filter((c) => c !== id) : [...value, id])
  }

  return (
    <Popover>
      <TileTrigger
        icon={<CollectionIcon className={PBBLS_ICON_SIZE.row} />}
        label={tileLabel}
        unset={editing && selected.length === 0}
        className={className}
        ariaLabel={
          selected.length > 0
            ? t("selectedAria", { names: selectedNames.join(", ") })
            : t("pickAria")
        }
      />
      <PopoverContent align="center" className="min-w-[200px]">
        {collections.length === 0 ? (
          <p className="px-2 py-4 text-center text-sm text-muted-foreground">
            {t("empty")}
          </p>
        ) : (
          <>
            {single && (
              <SelectableItem
                selected={value.length === 0}
                onSelect={() => onChange([])}
                className="text-muted-foreground"
              >
                {tEdit("none")}
              </SelectableItem>
            )}
            {collections.map((coll) => (
              <SelectableItem
                key={coll.id}
                selected={value.includes(coll.id)}
                onSelect={() => toggle(coll.id)}
              >
                {coll.name}
              </SelectableItem>
            ))}
          </>
        )}
      </PopoverContent>
    </Popover>
  )
}
