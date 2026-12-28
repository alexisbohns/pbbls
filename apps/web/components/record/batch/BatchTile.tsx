import type { ReactNode } from "react"
import { cn } from "@/lib/utils"

/** Three to a row, on the board and on the summary. */
export const BATCH_GRID = "grid grid-cols-3 gap-x-2.5"

type BatchTileProps = {
  /** Null where the file cannot be drawn: the tile stays plain. */
  src: string | null | undefined
  faded?: boolean
  /** Drawn over the photo. */
  children?: ReactNode
}

/** One photo of the batch. Its caption names it, so the picture says nothing more. */
export function BatchTile({ src, faded, children }: BatchTileProps) {
  return (
    <div className="relative aspect-[6/5] overflow-hidden rounded-lg bg-muted">
      {src && (
        // eslint-disable-next-line @next/next/no-img-element -- object URL
        <img
          src={src}
          alt=""
          className={cn("size-full object-cover transition-opacity motion-reduce:transition-none", faded && "opacity-40")}
        />
      )}
      {children}
    </div>
  )
}
