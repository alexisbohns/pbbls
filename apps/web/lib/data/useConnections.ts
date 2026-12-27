"use client"

import { useCallback, useEffect, useState } from "react"
import { useDataProvider } from "@/lib/data/provider-context"
import type {
  AcceptConnectionInviteResult,
  ConnectionInvite,
} from "@/lib/data/data-provider"
import type { Connection } from "@/lib/types"

/**
 * Mutual connections (M49). Fetched on demand rather than joining the eager
 * global store: connections are their own surface, refreshed on screen open —
 * no push, no realtime. `enabled: false` fetches nothing, for a caller that only
 * sometimes needs the names.
 *
 * Nothing here touches karma (design D9): the social graph must not be
 * karma-farmable, and none of the five connection RPCs emit events.
 */
export function useConnections(enabled = true) {
  const { provider, setStore } = useDataProvider()
  const [connections, setConnections] = useState<Connection[]>([])
  // Only "loading" when there is a provider to load from; unauthenticated has
  // nothing to fetch.
  const [loading, setLoading] = useState(() => provider !== null && enabled)
  const [error, setError] = useState<Error | null>(null)
  /** The list was read at least once: until then, an empty one says nothing. */
  const [loaded, setLoaded] = useState(false)
  const [attempt, setAttempt] = useState(0)

  // Invite creation is a WRITE (it mints a token), so consumers must gate it
  // on `ready` — calling before the provider exists throws.
  const ready = provider !== null

  useEffect(() => {
    if (!provider || !enabled) return
    let cancelled = false

    // `await Promise.resolve()` defers the state updates past the synchronous
    // render boundary to satisfy react-hooks/set-state-in-effect.
    void (async () => {
      await Promise.resolve()
      if (cancelled) return
      setLoading(true)
      setError(null)
      try {
        const rows = await provider.listConnections()
        if (cancelled) return
        setConnections(rows)
        setLoaded(true)
        setLoading(false)
      } catch (err) {
        if (cancelled) return
        console.error("[connections] load failed", err)
        setError(err instanceof Error ? err : new Error("Failed to load connections"))
        setLoading(false)
      }
    })()

    return () => {
      cancelled = true
    }
  }, [provider, enabled, attempt])

  const reload = useCallback(() => setAttempt((n) => n + 1), [])

  const createInvite = useCallback(
    async (rotate = false): Promise<ConnectionInvite> => {
      if (!provider) throw new Error("Not authenticated")
      return provider.createConnectionInvite(rotate)
    },
    [provider],
  )

  const acceptInvite = useCallback(
    async (token: string): Promise<AcceptConnectionInviteResult> => {
      if (!provider) throw new Error("Not authenticated")
      const result = await provider.acceptConnectionInvite(token)
      // Patch the local list so a same-session visit to /connections is fresh
      // even before its own load lands.
      const accepted: Connection = {
        id: result.connectionId,
        connectedAt: result.connectedAt,
        peer: result.peer,
      }
      setConnections((prev) => [accepted, ...prev.filter((c) => c.id !== accepted.id)])
      return result
    },
    [provider],
  )

  const removeConnection = useCallback(
    async (id: string, block = false): Promise<void> => {
      if (!provider) throw new Error("Not authenticated")
      if (block) {
        // Blocking is deliberate and heavier — keep the confirm dialog's busy
        // state honest: wait for the server before dropping the row.
        try {
          await provider.removeConnection(id, true)
          setStore(provider.getStore())
        } catch (err) {
          console.error("[connections] remove-and-block failed", err)
          throw err instanceof Error ? err : new Error("Failed to block connection")
        }
        setConnections((prev) => prev.filter((c) => c.id !== id))
        return
      }
      // Optimistic remove: drop the row immediately, restore it on failure.
      const previous = connections
      setConnections((prev) => prev.filter((c) => c.id !== id))
      try {
        await provider.removeConnection(id, false)
        setStore(provider.getStore())
      } catch (err) {
        console.error("[connections] remove failed", err)
        setConnections(previous)
        throw err instanceof Error ? err : new Error("Failed to remove connection")
      }
    },
    [provider, setStore, connections],
  )

  return { connections, loading, loaded, error, ready, reload, createInvite, acceptInvite, removeConnection }
}
