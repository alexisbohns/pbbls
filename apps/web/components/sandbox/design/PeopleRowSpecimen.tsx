"use client"

import { useState } from "react"
import { PeopleRow } from "@/components/moment/PeopleRow"
import { PeopleSheet } from "@/components/moment/PeopleSheet"
import { useMoments } from "@/lib/data/useMoments"
import { useSouls } from "@/lib/data/useSouls"
import type { Moment } from "@/lib/types"
import { Specimen } from "./Specimen"
import { SpecimenState } from "./SpecimenState"

const STATES: readonly { label: string; count: number }[] = [
  { label: "nobody", count: 0 },
  { label: "one person", count: 1 },
  { label: "two", count: 2 },
  { label: "many", count: Number.POSITIVE_INFINITY },
]

/** The row in its four states, over a fixture moment; any of them opens the sheet. */
export function PeopleRowSpecimen() {
  const { moments } = useMoments()
  const { souls } = useSouls()
  const [opened, setOpened] = useState<Moment | null>(null)
  const [open, setOpen] = useState(false)
  const base = moments[0]

  return (
    <Specimen id="people-row">
      {base &&
        STATES.map(({ label, count }) => {
          const moment: Moment = { ...base, soul_ids: souls.slice(0, count).map((s) => s.id) }
          return (
            <SpecimenState key={label} label={label}>
              <div className="w-72">
                <PeopleRow
                  moment={moment}
                  onOpen={() => {
                    setOpened(moment)
                    setOpen(true)
                  }}
                />
              </div>
            </SpecimenState>
          )
        })}
      {opened && <PeopleSheet moment={opened} open={open} onOpenChange={setOpen} />}
    </Specimen>
  )
}
