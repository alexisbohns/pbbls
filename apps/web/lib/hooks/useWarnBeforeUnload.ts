"use client"

import { useEffect } from "react"

/** The browser asks before the tab is closed or reloaded, while `active`. */
export function useWarnBeforeUnload(active: boolean) {
  useEffect(() => {
    if (!active) return
    const warn = (event: BeforeUnloadEvent) => event.preventDefault()
    window.addEventListener("beforeunload", warn)
    return () => window.removeEventListener("beforeunload", warn)
  }, [active])
}
