"use client"

import type { ReactNode } from "react"
import { useKeyboardOpen } from "@/lib/hooks/useKeyboardOpen"
import { cn } from "@/lib/utils"

/** Down to the bottom edge, past <main>'s padding, where the bar sits. */
export const MOMENT_SCREEN =
  "relative mx-auto -mb-[calc(2rem+var(--safe-area-bottom))] flex min-h-[calc(100dvh-2rem-var(--safe-area-top))] w-full max-w-lg flex-col gap-3.5"

/**
 * Exactly the screen's height, so the form scrolls and the bar stays. Too short
 * for both (landscape): the page flows.
 */
export const MOMENT_SCREEN_PINNED = "[@media(min-height:35rem)]:h-[calc(100dvh-2rem-var(--safe-area-top))]"

/** Where the keep bar sits: the screen's bottom edge, or its line over the keyboard. */
export function MomentScreenBar({ children }: { children: ReactNode }) {
  const { open } = useKeyboardOpen()
  return <div className={cn("-mx-4 mt-auto", !open && "bg-surface pb-[var(--safe-area-bottom)]")}>{children}</div>
}
