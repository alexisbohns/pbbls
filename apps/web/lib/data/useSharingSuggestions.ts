"use client"

import { useEffect, useMemo, useState } from "react"
import { useDataProvider } from "@/lib/data/provider-context"
import { orderSuggestions } from "@/lib/sharing/faces"
import type { Connection } from "@/lib/types"

type Answer = { momentId: string | null; serverIds: string[] | null }

/**
 * Who to suggest sharing a moment with, best first (F13). Asked once per
 * moment, and empty until the answer: showing a guess first would swap the
 * faces under a finger. A failed call gives the newest connections.
 */
export function useSharingSuggestions(momentId: string | null, connections: readonly Connection[]): string[] {
  const { provider } = useDataProvider()
  const [answer, setAnswer] = useState<Answer | null>(null)

  useEffect(() => {
    if (!provider) return
    let cancelled = false
    void (async () => {
      let serverIds: string[] | null = null
      try {
        serverIds = await provider.sharingSuggestions(momentId)
      } catch (err) {
        console.warn("[sharing] suggestions failed", err)
      }
      if (!cancelled) setAnswer({ momentId, serverIds })
    })()
    return () => {
      cancelled = true
    }
  }, [provider, momentId])

  return useMemo(
    () => (answer && answer.momentId === momentId ? orderSuggestions(answer.serverIds, connections) : []),
    [answer, momentId, connections],
  )
}
