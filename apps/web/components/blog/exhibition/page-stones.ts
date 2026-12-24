"use client"

import { createContext } from "react"
import type { ExhibitStone } from "@/lib/blog/exhibitions/types"

export interface PageStones {
  /** The stone being read aloud. */
  looked: ExhibitStone
  look: (stone: ExhibitStone) => void
  /** The reader's own stone. */
  made: ExhibitStone
  make: (stone: ExhibitStone) => void
}

export const PageStonesContext = createContext<PageStones | null>(null)
