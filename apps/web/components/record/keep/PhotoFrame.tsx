import type { ReactNode } from "react"
import { cn } from "@/lib/utils"

type PhotoFrameProps = {
  src: string
  alt: string
  /** Beside the name, over an on-screen keyboard. */
  small?: boolean
  /** The full photo's height, where the page has less room than the default. */
  heightClass?: string
  /** Drawn over the photo. */
  children?: ReactNode
}

/** The moment's photo at the top of its page; it shrinks beside the name, and never disappears (F11). */
export function PhotoFrame({ src, alt, small, heightClass = "h-55", children }: PhotoFrameProps) {
  return (
    <div
      className={cn(
        "relative shrink-0 transition-[width,height] duration-200 motion-reduce:transition-none",
        small ? "size-18" : ["w-full", heightClass],
      )}
    >
      {/* eslint-disable-next-line @next/next/no-img-element -- object or signed storage URL */}
      <img src={src} alt={alt} className={cn("size-full object-cover", small ? "rounded-xl" : "rounded-2xl")} />
      {children}
    </div>
  )
}
