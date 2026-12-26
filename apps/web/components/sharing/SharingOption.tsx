import type { PbblsIconComponent } from "@/lib/icons/pbbls-icon"
import { PBBLS_ICON_SIZE } from "@/lib/icons/pbbls-icon"
import { cn } from "@/lib/utils"

type SharingOptionProps = {
  /** The radio group's name. */
  name: string
  label: string
  /** A second line: the names picked, or who the choice reaches. */
  detail?: string
  icon: PbblsIconComponent
  checked: boolean
  disabled?: boolean
  onSelect: () => void
}

/** One choice of a radio group, a native radio under a card: arrows, focus and the label come with it. */
export function SharingOption({ name, label, detail, icon: Icon, checked, disabled, onSelect }: SharingOptionProps) {
  return (
    <label
      className={cn(
        "flex min-h-12 w-full items-center gap-3 rounded-xl border p-3 text-left transition-colors has-focus-visible:ring-2 has-focus-visible:ring-ring motion-reduce:transition-none",
        checked ? "border-primary bg-primary/10" : "border-border bg-card",
        disabled ? "opacity-60" : cn("cursor-pointer", !checked && "hover:bg-muted"),
      )}
    >
      <input type="radio" name={name} checked={checked} disabled={disabled} onChange={onSelect} className="sr-only" />
      <Icon className={cn(PBBLS_ICON_SIZE.row, "shrink-0", checked ? "text-primary" : "text-muted-foreground")} />
      <span className="flex min-w-0 flex-col">
        <span className={cn("text-sm font-medium", checked && "text-primary")}>{label}</span>
        {detail && <span className="text-xs break-words text-muted-foreground">{detail}</span>}
      </span>
    </label>
  )
}
