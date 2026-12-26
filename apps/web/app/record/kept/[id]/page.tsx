"use client"

import { use } from "react"
import { KeptPage } from "@/components/record/kept/KeptPage"
import { keptFrom } from "@/lib/record/kept"

/**
 * A moment just kept (#1516). Under `/record` for the immersive chrome, the
 * auth gate and the store gating. `?from=camera` changes where Done lands.
 */
export default function KeptMomentPage({
  params,
  searchParams,
}: {
  params: Promise<{ id: string }>
  searchParams: Promise<{ from?: string | string[] }>
}) {
  const { id } = use(params)
  const { from } = use(searchParams)
  const momentId = id.toLowerCase()
  return <KeptPage key={momentId} momentId={momentId} from={keptFrom(from)} />
}
