"use client"

import { useEffect, useId, useRef, type ReactNode } from "react"
import { Loader2 } from "lucide-react"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

export type Ask = {
  /** Another one is another question: its buttons start afresh. */
  id: string
  drawing: ReactNode
  title: string
  detail?: string
  error?: string | null
  yes: string
  no: string
  /** The answer Yes is being written. */
  busy: boolean
  onYes: () => void
  onNo: () => void
}

/** A question about one person, with Yes and No. Always mounted, so that it is announced when it arrives. */
export function AskCard({ ask }: { ask: Ask | null }) {
  const id = useId()
  return (
    <div
      role={ask ? "group" : undefined}
      aria-labelledby={ask ? id : undefined}
      className={ask ? "flex flex-col gap-3" : "sr-only"}
    >
      <div className={cn(ask && "flex items-center gap-3")}>
        {ask?.drawing}
        <div role="status" className="min-w-0 flex-1">
          {ask && (
            <p id={id} className="font-semibold text-balance break-words">
              {ask.title}
            </p>
          )}
          {ask?.detail && <p className="text-sm text-muted-foreground">{ask.detail}</p>}
        </div>
      </div>
      {ask?.error && (
        <p role="alert" className="rounded-md bg-destructive/10 px-3 py-2 text-sm text-destructive">
          {ask.error}
        </p>
      )}
      {ask && <AskButtons key={ask.id} {...ask} />}
    </div>
  )
}

/** A second tap meant for what was there before must not answer a question nobody has read. */
const SETTLE_MS = 500

function AskButtons({ yes, no, busy, onYes, onNo }: Ask) {
  const shownAt = useRef(Number.POSITIVE_INFINITY)
  useEffect(() => {
    shownAt.current = performance.now()
  }, [])

  const answer = (run: () => void) => {
    if (!busy && performance.now() - shownAt.current >= SETTLE_MS) run()
  }

  // Not `disabled` while it runs: that would drop the focus.
  const locked = "h-12 rounded-full text-base font-semibold aria-disabled:cursor-default aria-disabled:opacity-60"
  return (
    <div className="flex items-center gap-2">
      <Button
        type="button"
        aria-disabled={busy || undefined}
        onClick={() => answer(onYes)}
        className={cn(
          locked,
          "min-w-0 flex-1 bg-accent px-4 text-accent-foreground m3:bg-m3-primary-container m3:text-m3-on-primary-container",
        )}
      >
        {busy && <Loader2 className="size-4 animate-spin motion-reduce:animate-none" aria-hidden />}
        {yes}
      </Button>
      <Button
        type="button"
        variant="ghost"
        aria-disabled={busy || undefined}
        onClick={() => answer(onNo)}
        className={cn(locked, "min-w-20 px-4 text-primary hover:text-primary")}
      >
        {no}
      </Button>
    </div>
  )
}
