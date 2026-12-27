"use client"

import { use } from "react"
import { SentenceFlow } from "@/components/record/sentence/SentenceFlow"
import { completeFrom } from "@/lib/record/kept"

/**
 * The sentence that makes one moment a pebble (#1050, #1516). Under `/record` for the immersive chrome,
 * the auth gate and the store gating, with no layout edits. `?from=kept` or
 * `?from=camera` marks a flow opened from the kept page, where ✕ returns.
 */
export default function CompletePage({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>
  searchParams: Promise<{ from?: string | string[] }>
}) {
  const { id } = use(params)
  const { from } = use(searchParams)
  return <SentenceFlow momentId={id.toLowerCase()} from={completeFrom(from)} />
}
