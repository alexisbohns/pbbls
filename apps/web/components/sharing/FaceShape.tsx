import type { ReactNode } from "react"
import { FACE_SHAPES, type FaceShapeName } from "@/components/sharing/face-shapes"
import { cn } from "@/lib/utils"

/** `lit` is picked, `open` can be, `faded` is a person not picked, `add` is Other, `count` is "+N". */
export type FaceTone = "lit" | "open" | "faded" | "add" | "count"

const TONES: Record<FaceTone, { shape: string; content: string }> = {
  lit: { shape: "fill-primary stroke-primary", content: "text-primary-foreground" },
  open: { shape: "fill-card stroke-muted-foreground/40", content: "text-foreground" },
  faded: { shape: "fill-muted/40 stroke-border", content: "text-muted-foreground" },
  add: { shape: "fill-transparent stroke-muted-foreground/60", content: "text-muted-foreground" },
  count: { shape: "fill-accent stroke-accent", content: "text-accent-foreground" },
}

const SIZES = {
  // On a narrow screen the row's shapes give way to their column.
  row: { shape: "aspect-square w-13 max-w-full min-w-0", content: "size-6 text-lg" },
  line: { shape: "size-9 shrink-0", content: "size-4 text-sm" },
  badge: { shape: "size-7 shrink-0", content: "size-4 text-[0.6875rem]" },
}

type FaceShapeProps = {
  shape: FaceShapeName
  tone: FaceTone
  /** `line` is the smaller cut over the keyboard, `badge` the one beside a name. */
  size?: keyof typeof SIZES
  /** Overlapped by its neighbour: a rim in the bar's colour keeps them apart. */
  stacked?: boolean
  children: ReactNode
}

/** One shape of the faces row with its drawing. Decorative: the words beside it name it. */
export function FaceShape({ shape, tone, size = "row", stacked, children }: FaceShapeProps) {
  return (
    <span
      aria-hidden
      className={cn(
        "relative grid place-items-center",
        SIZES[size].shape,
        TONES[tone].content,
      )}
    >
      <svg viewBox="0 0 52 52" className="absolute inset-0 size-full overflow-visible">
        <path
          d={FACE_SHAPES[shape]}
          strokeWidth={stacked ? 2 : 1.5}
          strokeDasharray={tone === "add" ? "4 3.5" : undefined}
          className={cn(TONES[tone].shape, stacked && "stroke-surface")}
        />
      </svg>
      <span className={cn("relative grid place-items-center font-semibold", SIZES[size].content)}>
        {children}
      </span>
    </span>
  )
}
