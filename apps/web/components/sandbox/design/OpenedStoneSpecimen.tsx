"use client"

import { useState } from "react"
import { OpenedStone } from "@/components/pebble/stone/OpenedStone"
import { Button } from "@/components/ui/button"
import { useMoments } from "@/lib/data/useMoments"
import { Specimen } from "./Specimen"

/** The stone shown alone (#1887), at the read page's size and at the success step's. */
export function OpenedStoneSpecimen() {
  const { moments } = useMoments()
  const [turn, setTurn] = useState(0)
  const moment = moments.find((m) => m.pebble)
  if (!moment) return null
  return (
    <Specimen id="opened-stone" note="Springs in, then its light follows the mouse, or a finger on the stone. Still under reduced motion.">
      <div key={turn} className="flex flex-wrap items-center gap-16 p-8">
        <OpenedStone moment={moment} displayed={100} />
        <OpenedStone moment={moment} displayed={224} />
      </div>
      <Button variant="outline" onClick={() => setTurn(turn + 1)}>
        Replay
      </Button>
    </Specimen>
  )
}
