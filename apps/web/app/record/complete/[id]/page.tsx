"use client"

import { use } from "react"
import { CompleteFlow } from "@/components/record/complete/CompleteFlow"
import { completeFrom } from "@/lib/record/kept"

/**
 * Complete for one moment (#1050). Under `/record` for the immersive chrome,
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
  return <CompleteFlow momentId={id.toLowerCase()} from={completeFrom(from)} />
}
