import { Globe, Lock, People, Person } from "@pbbls/icons"
import type { FaceShapeName } from "@/components/sharing/face-shapes"
import type { PbblsIconComponent } from "@/lib/icons/pbbls-icon"
import type { MomentAudience } from "@/lib/types"

/** One icon per level, wherever the audience shows. */
export const AUDIENCE_ICONS: Record<MomentAudience, PbblsIconComponent> = {
  secret: Lock,
  people: Person,
  connections: People,
  public: Globe,
}

/** The faces row's outline for each level; a person has theirs. */
export const AUDIENCE_SHAPES: Record<MomentAudience, FaceShapeName> = {
  secret: "moi",
  people: "gens",
  connections: "tout",
  public: "public",
}
