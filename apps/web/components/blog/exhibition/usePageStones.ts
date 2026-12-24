"use client"

import { useContext } from "react"
import { PageStonesContext, type PageStones } from "./page-stones"

export function usePageStones(): PageStones {
  const stones = useContext(PageStonesContext)
  if (!stones) throw new Error("usePageStones: no PageStonesProvider above")
  return stones
}
