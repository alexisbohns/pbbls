"use client"

import { Suspense, useState } from "react"
import { useSearchParams } from "next/navigation"
import { KeepFlow } from "@/components/record/keep/KeepFlow"
import { keepStart } from "@/lib/record/keep-flow"

/**
 * Keeping a moment (#1516): the start page, then the moment page. The one way
 * to record on web. `?start=write` (Home's Quick moment) opens on the moment
 * page. Completing a moment into a pebble is `/record/complete/[id]`.
 */
export default function RecordPage() {
  // The page is prerendered without a query: the address is read in the browser.
  return (
    <Suspense>
      <RecordFromAddress />
    </Suspense>
  )
}

function RecordFromAddress() {
  const params = useSearchParams()
  // Where the flow opened, for as long as it is open.
  const [start] = useState(() => keepStart(params.get("start")))
  return <KeepFlow start={start} />
}
