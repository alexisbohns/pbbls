"use client"

import { useState } from "react"
import { ChevronRight, Loader2 } from "lucide-react"
import { Collection as CollectionIcon } from "@pbbls/icons"
import { useTranslations } from "next-intl"
import { CollectionPickerContent } from "@/components/record/CollectionPickerContent"
import { PickerSheet } from "@/components/ui/PickerSheet"
import { SelectableItem } from "@/components/ui/SelectableItem"
import { SheetTrigger } from "@/components/ui/sheet"
import { singleSelect } from "@/lib/data/moment-edit"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import type { Collection } from "@/lib/types"
import { cn } from "@/lib/utils"

type CollectionSheetProps = {
  value: readonly string[]
  /** Zero or one id (R13, PD-W11). */
  onChange: (ids: string[]) => void
  collections: Collection[]
  /** Keeps the sheet closed while a pick is being saved. */
  saving: boolean
}

/** The pebble's collection, on one line that opens the list. A pick is the choice: the sheet closes. */
export function CollectionSheet({ value, onChange, collections, saving }: CollectionSheetProps) {
  const t = useTranslations("record.collection")
  const tEdit = useTranslations("moment.editPebble")
  const [open, setOpen] = useState(false)
  const names = collections.filter((c) => value.includes(c.id)).map((c) => c.name)

  const pick = (ids: string[]) => {
    setOpen(false)
    onChange(ids)
  }

  return (
    <PickerSheet
      open={open}
      onOpenChange={(next) => setOpen(next && !saving)}
      title={t("title")}
      closeLabel={t("close")}
      trigger={
        <SheetTrigger
          aria-label={names.length > 0 ? t("selectedAria", { names: names.join(", ") }) : undefined}
          className="flex min-h-12 w-full cursor-pointer items-center gap-3 rounded-xl bg-surface px-4 py-2 text-left text-sm font-medium text-foreground transition-colors outline-none hover:bg-muted/70 focus-visible:ring-2 focus-visible:ring-ring motion-reduce:transition-none"
        >
          <CollectionIcon className={cn(PBBLS_ICON_SIZE.inline, "shrink-0 text-muted-foreground")} />
          <span className="min-w-0 flex-1 break-words">{names.length > 0 ? names.join(", ") : t("tilePickAria")}</span>
          {saving ? (
            <Loader2 className="size-4 shrink-0 animate-spin text-muted-foreground motion-reduce:animate-none" aria-hidden />
          ) : (
            <ChevronRight className="size-4 shrink-0 text-muted-foreground" aria-hidden />
          )}
        </SheetTrigger>
      }
    >
      {collections.length > 0 && (
        <SelectableItem selected={value.length === 0} onSelect={() => pick([])} className="py-2 text-muted-foreground">
          {tEdit("none")}
        </SelectableItem>
      )}
      <CollectionPickerContent collections={collections} selectedIds={[...value]} onToggle={(id) => pick(singleSelect(value, id, true))} />
    </PickerSheet>
  )
}
