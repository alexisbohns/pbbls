"use client"

import { useState } from "react"
import { useAuth } from "@/lib/data/auth-context"
import type { DraftStorage } from "@/lib/record/complete-draft-store"
import { decline, declinePair, isDeclined } from "@/lib/sharing/link-declines"

/** Runs one storage access; a throw (private mode, blocked site data) is logged and reads as null. */
function guarded<T>(label: string, run: (store: DraftStorage) => T): T | null {
  try {
    return run(window.localStorage)
  } catch (err) {
    console.warn(`[link-declines] ${label} failed`, err)
    return null
  }
}

/** The links this account said No to, on this device. With no storage, a No lasts for the page. */
export function useLinkDeclines() {
  const { user } = useAuth()
  const ownerId = user?.id ?? null
  const [here, setHere] = useState<readonly string[]>([])

  return {
    isDeclined: (soulId: string, connectionId: string): boolean =>
      here.includes(declinePair(soulId, connectionId)) ||
      (ownerId !== null && (guarded("read", (store) => isDeclined(store, ownerId, soulId, connectionId)) ?? false)),
    decline: (soulId: string, connectionId: string): void => {
      setHere((pairs) => [...pairs, declinePair(soulId, connectionId)])
      if (ownerId) guarded("write", (store) => decline(store, ownerId, soulId, connectionId))
    },
  }
}
