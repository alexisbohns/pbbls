"use client"

import { useEffect, useMemo, useRef, useState } from "react"
import { useDataProvider } from "@/lib/data/provider-context"
import { orderSuggestions, suggestAgain } from "@/lib/sharing/faces"
import type { Connection } from "@/lib/types"

type Answer = { momentId: string | null; serverIds: string[] | null }

/**
 * Who to suggest sharing a moment with, best first (F13). Asked once per
 * moment, and empty until the answer: showing a guess first would swap the
 * faces under a finger. A failed call gives the newest connections. Asked again
 * when `noted` changes: whoever is picked then keeps their place, and a failure
 * leaves the row as it is.
 */
export function useSharingSuggestions(
  momentId: string | null,
  connections: readonly Connection[],
  { noted = "", pickedIds }: { noted?: string; pickedIds: readonly string[] },
): string[] {
  const { provider } = useDataProvider()
  const [answer, setAnswer] = useState<Answer | null>(null)

  const latest = useRef({ connections, pickedIds })
  useEffect(() => {
    latest.current = { connections, pickedIds }
  })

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
      if (cancelled) return
      const row = latest.current
      setAnswer((shown) => {
        if (!shown || shown.momentId !== momentId) return { momentId, serverIds }
        if (serverIds === null) return shown
        const next = orderSuggestions(serverIds, row.connections)
        return { momentId, serverIds: suggestAgain(orderSuggestions(shown.serverIds, row.connections), next, row.pickedIds) }
      })
    })()
    return () => {
      cancelled = true
    }
  }, [provider, momentId, noted])

  return useMemo(
    () => (answer && answer.momentId === momentId ? orderSuggestions(answer.serverIds, connections) : []),
    [answer, momentId, connections],
  )
}
