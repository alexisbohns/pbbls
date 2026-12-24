"use client"

import { useMemo, useState, type ReactNode } from "react"
import { HOME_STONE } from "@/lib/blog/posts/what-a-day-is-made-of"
import { PageStonesContext } from "./page-stones"

/** What the sections hand to one another: the stone looked at, and the stone made. */
export function PageStonesProvider({ children }: { children: ReactNode }) {
  const [looked, look] = useState(HOME_STONE)
  const [made, make] = useState(HOME_STONE)
  const value = useMemo(() => ({ looked, look, made, make }), [looked, made])
  return <PageStonesContext.Provider value={value}>{children}</PageStonesContext.Provider>
}
