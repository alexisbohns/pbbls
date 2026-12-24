import { Globe, Lock, People, Person } from "@pbbls/icons"
import type { PbblsIconComponent } from "@/lib/icons/pbbls-icon"
import type { MomentAudience } from "@/lib/types"

/** One icon per level, wherever the audience shows. */
export const AUDIENCE_ICONS: Record<MomentAudience, PbblsIconComponent> = {
  secret: Lock,
  people: Person,
  connections: People,
  public: Globe,
}
