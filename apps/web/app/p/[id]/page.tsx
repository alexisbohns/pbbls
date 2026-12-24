import { cache } from "react"
import type { Metadata } from "next"
import { notFound } from "next/navigation"
import { createServerSupabaseClient } from "@/lib/supabase/server"
import { SharedMomentView } from "@/components/shared-moment/SharedMomentView"
import type { LinkedMoment } from "@/lib/types"
import { linkedMomentFromRpc } from "@/lib/data/shared-moment-row"

// The public share-by-link page (M51) — pattern: /u/[handle]. Anonymous-
// friendly by construction: get_shared_moment is granted to `anon`, so the
// cookie-bound server client works with or without a session. The RPC returns
// null for every id that is not public — all land on notFound(), so a revoked
// share dies without revealing it ever existed. The id is a moment id or its
// owner's pebble id: links already sent carry the latter (#1850).

type Params = { params: Promise<{ id: string }> }

// The uuid IS the capability (122 unguessable bits); anything that isn't one
// can't be a moment. Rejecting it here keeps a mangled link a 404 — passed
// through, the RPC's uuid cast would turn it into a 500.
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

// `cache` dedupes within a single request: generateMetadata and the page both
// need the moment, and an unauthenticated RPC call is not free.
const fetchSharedMoment = cache(
  async (id: string): Promise<LinkedMoment | null> => {
    if (!UUID_RE.test(id)) return null
    const supabase = await createServerSupabaseClient()
    const { data, error } = await supabase.rpc("get_shared_moment", { p_id: id })
    if (error) {
      console.error("[shared-moment] get_shared_moment failed:", error.message)
      return null
    }
    return linkedMomentFromRpc(data)
  },
)

export async function generateMetadata({ params }: Params): Promise<Metadata> {
  const { id } = await params
  const moment = await fetchSharedMoment(id)
  // Not-found pages keep the default app metadata — no per-id signal for ids
  // that are not public or unknown.
  if (!moment) return {}

  // No photo here: a preview is copied into the messaging service the link is
  // sent through, and withdrawing the moment would not remove it (#1849).
  const title = moment.name ?? "A shared moment"
  const description = "A moment kept on Pebbles."
  return {
    title,
    description,
    openGraph: {
      title,
      description,
      type: "article",
      url: `/p/${moment.id}`,
    },
    twitter: {
      card: "summary",
      title,
      description,
    },
  }
}

export default async function SharedMomentPage({ params }: Params) {
  const { id } = await params
  const moment = await fetchSharedMoment(id)
  if (!moment) notFound()
  return <SharedMomentView moment={moment} />
}
