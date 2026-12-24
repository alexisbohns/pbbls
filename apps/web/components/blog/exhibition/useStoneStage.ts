"use client"

import { useContext, useSyncExternalStore } from "react"
import { StageContext } from "./stage-context"
import type { StageStatus, StoneEngine } from "./stone-engine"

/** The page's engine, and whether its stones are drawn live. */
export function useStoneStage(): { engine: StoneEngine; status: StageStatus } {
  const engine = useContext(StageContext)
  if (!engine) throw new Error("useStoneStage: no StoneStageProvider above")
  const status = useSyncExternalStore(engine.subscribe, engine.getStatus, () => "loading" as const)
  return { engine, status }
}
