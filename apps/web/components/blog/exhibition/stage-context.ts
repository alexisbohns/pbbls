"use client"

import { createContext } from "react"
import type { StoneEngine } from "./stone-engine"

export const StageContext = createContext<StoneEngine | null>(null)
