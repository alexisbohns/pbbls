"use client"

import { useEffect, useState, type ReactNode } from "react"
import { useTheme } from "next-themes"
import { StageContext } from "./stage-context"
import { StoneEngine } from "./stone-engine"

/** Owns the one engine the page's stones share, and tells it when night falls. */
export function StoneStageProvider({ children }: { children: ReactNode }) {
  const [engine] = useState(() => new StoneEngine())
  const { resolvedTheme } = useTheme()

  useEffect(() => engine.start(), [engine])
  useEffect(() => engine.setNight(resolvedTheme === "dark"), [engine, resolvedTheme])

  return <StageContext.Provider value={engine}>{children}</StageContext.Provider>
}
