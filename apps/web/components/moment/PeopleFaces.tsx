"use client"

import { Person } from "@pbbls/icons"
import { GlyphPreview } from "@/components/glyphs/GlyphPreview"
import { FaceShape } from "@/components/sharing/FaceShape"
import { peopleOf } from "@/lib/data/moment-people"
import { useSouls } from "@/lib/data/useSouls"
import { useUsableGlyphs } from "@/lib/data/useUsableGlyphs"

const SHOWN = 3

/** Who was there, small, beside the moment's name: three faces at most, then "+N". Decorative. */
export function PeopleFaces({ soulIds }: { soulIds: readonly string[] }) {
  const { souls } = useSouls()
  const { glyphs } = useUsableGlyphs()
  const people = peopleOf(soulIds, souls)
  if (people.length === 0) return null

  return (
    <span aria-hidden className="flex shrink-0 -space-x-2">
      {people.slice(0, SHOWN).map((soul) => {
        const mark = glyphs.find((glyph) => glyph.id === soul.glyph_id)
        return (
          <FaceShape key={soul.id} shape="gens" tone="open" size="badge">
            {mark ? <GlyphPreview mark={mark} className="size-full" /> : <Person className="size-full" />}
          </FaceShape>
        )
      })}
      {people.length > SHOWN && (
        <FaceShape shape="gens" tone="count" size="badge">
          +{people.length - SHOWN}
        </FaceShape>
      )}
    </span>
  )
}
