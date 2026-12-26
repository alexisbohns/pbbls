import { Person } from "@pbbls/icons"
import { PeerGlyphIcon } from "@/components/connections/PeerGlyphIcon"
import type { Connection } from "@/lib/types"

/** A connection's glyph inside their shape; the person icon while they have none or are not known yet. */
export function PersonDrawing({ connection }: { connection: Connection | undefined }) {
  const glyph = connection?.peer.glyph
  return glyph ? <PeerGlyphIcon glyph={glyph} className="size-full" /> : <Person className="size-full" />
}
