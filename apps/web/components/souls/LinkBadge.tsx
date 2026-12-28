import { Link } from "@pbbls/icons"
import { cn } from "@/lib/utils"

/** The small mark of a person linked to a connection, on the corner of their drawing. Decorative: the words say it. */
export function LinkBadge({ className }: { className?: string }) {
  return (
    <span
      aria-hidden
      className={cn(
        "absolute -right-1 -bottom-1 grid size-5 place-items-center rounded-full bg-primary text-primary-foreground ring-2 ring-background",
        className,
      )}
    >
      <Link className="size-4" />
    </span>
  )
}
