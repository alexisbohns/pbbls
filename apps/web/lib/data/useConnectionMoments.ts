"use client"

import { useCallback, useEffect, useRef, useState } from "react"
import { useDataProvider } from "@/lib/data/provider-context"
import type { ConnectionMoment } from "@/lib/types"

/**
 * The moments one connection shares with the viewer (#1850), a page at a time.
 * Fetched on screen open like the connections list; `notFound` covers both a
 * foreign and a removed connection id (indistinguishable by design).
 */
export function useConnectionMoments(connectionId: string) {
  const { provider } = useDataProvider()
  const [moments, setMoments] = useState<ConnectionMoment[]>([])
  const [hasMore, setHasMore] = useState(false)
  const [notFound, setNotFound] = useState(false)
  const [loading, setLoading] = useState(() => provider !== null)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<Error | null>(null)
  const [moreError, setMoreError] = useState(false)
  // Bumped by every fresh load, so a page asked for before it is dropped.
  const generation = useRef(0)

  useEffect(() => {
    if (!provider) return
    const mine = ++generation.current
    let cancelled = false
    // `await Promise.resolve()` defers the state updates past the synchronous
    // render boundary (mirrors useConnections) to satisfy
    // react-hooks/set-state-in-effect.
    void (async () => {
      await Promise.resolve()
      if (cancelled) return
      setLoading(true)
      setLoadingMore(false)
      setError(null)
      setMoreError(false)
      setNotFound(false)
      setMoments([])
      setHasMore(false)
      try {
        const page = await provider.listConnectionMoments(connectionId)
        if (cancelled) return
        if (page === null) setNotFound(true)
        else {
          setMoments(page.moments)
          setHasMore(page.hasMore)
        }
        setLoading(false)
      } catch (err) {
        if (cancelled) return
        console.error("[connection-moments] load failed", err)
        setError(err instanceof Error ? err : new Error("Failed to load shared moments"))
        setLoading(false)
      }
    })()
    return () => {
      cancelled = true
      if (generation.current === mine) generation.current += 1
    }
  }, [provider, connectionId])

  const loadMore = useCallback(async () => {
    const last = moments.at(-1)
    if (!provider || !last || loadingMore) return
    const mine = generation.current
    setLoadingMore(true)
    setMoreError(false)
    try {
      const page = await provider.listConnectionMoments(connectionId, last)
      if (generation.current !== mine) return
      if (page === null) setNotFound(true)
      else {
        setMoments((shown) => [...shown, ...page.moments])
        setHasMore(page.hasMore)
      }
    } catch (err) {
      if (generation.current !== mine) return
      console.error("[connection-moments] next page failed", err)
      setMoreError(true)
    }
    setLoadingMore(false)
  }, [provider, connectionId, moments, loadingMore])

  return { moments, hasMore, loadMore, loadingMore, moreError, notFound, loading, error }
}
