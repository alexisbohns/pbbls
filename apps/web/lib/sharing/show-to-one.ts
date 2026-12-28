import type { DataProvider } from "@/lib/data/data-provider"
import { MomentWriteError } from "@/lib/data/moment-write-error"
import type { Connection } from "@/lib/types"
import { acceptShow } from "./proposals"

/** `sheet`: the owner has to choose there first. Only `shared` wrote something. */
export type ShowOutcome = "shared" | "sheet" | "seen" | "notConnected"

/**
 * Shows a moment to one more connection, from who sees it on the server NOW:
 * the write replaces the whole choice, so what this page remembers could bring
 * back someone removed on another device, or narrow a wider sharing. Throws
 * when the read or the write fails; after a failed read nothing was sent.
 */
export async function showToOne(
  provider: Pick<DataProvider, "getStore" | "refreshMomentSharing" | "setMomentAudience">,
  momentId: string,
  connectionId: string,
  connections: readonly Connection[] | null,
): Promise<ShowOutcome> {
  const sharing = await provider.refreshMomentSharing(momentId)
  const moment = provider.getStore().moments.find((m) => m.id === momentId)
  if (!moment) throw new MomentWriteError("set_moment_audience", { message: "moment_not_found", code: "P0002" })
  const answer = acceptShow({ ...moment, sharing }, connectionId, connections)
  if (answer.kind !== "share") return answer.kind
  await provider.setMomentAudience(momentId, answer.sharing)
  return "shared"
}
