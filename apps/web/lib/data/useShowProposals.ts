"use client"

import { useState } from "react"
import { useConnections } from "@/lib/data/useConnections"
import { useSouls } from "@/lib/data/useSouls"
import { showProposals } from "@/lib/sharing/proposals"
import type { Connection, Moment } from "@/lib/types"

export type NextProposal = { soulId: string; connection: Connection }

/**
 * Whom to offer to show the moment to, after people were added to it (F15): one
 * at a time, and only while they cannot see it. Nothing is stored: a No, or
 * leaving the page, is for this time only.
 */
export function useShowProposals(moment: Moment) {
  const { souls } = useSouls()
  const [asked, setAsked] = useState<{ momentId: string; soulIds: readonly string[] }>({ momentId: "", soulIds: [] })
  // Those added to one moment are never asked about on another.
  const soulIds = asked.momentId === moment.id ? asked.soulIds : []
  // Someone with no link is never asked about: nothing to read for them.
  const { connections, loaded, error, reload } = useConnections(
    souls.some((s) => s.connection_id !== null && soulIds.includes(s.id)),
  )
  const known = loaded && !error

  const [first] = known ? showProposals(soulIds, souls, connections, moment) : []
  const connection = first && connections.find((c) => c.id === first.connectionId)
  const next: NextProposal | null = connection ? { soulId: first.soulId, connection } : null

  const momentId = moment.id
  return {
    next,
    connections,
    reload,
    /** The people a save just added. */
    offer: (added: readonly string[]) =>
      setAsked((was) => ({
        momentId,
        soulIds: [...new Set([...(was.momentId === momentId ? was.soulIds : []), ...added])],
      })),
    /** Answered, one way or the other. */
    settle: (soulId: string) =>
      setAsked((was) => ({ ...was, soulIds: was.soulIds.filter((id) => id !== soulId) })),
  }
}

export type ShowProposals = ReturnType<typeof useShowProposals>
