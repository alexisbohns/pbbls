/** The nine final materials, by id. */
import type { MaterialId, StoneConcept } from "../types"
import { hotCrack } from "./hot-crack"
import { labradorite } from "./labradorite"
import { malachite } from "./malachite"
import { mendedBasalt } from "./mended-basalt"
import { nicolo } from "./nicolo"
import { nightOpal } from "./night-opal"
import { onyx } from "./onyx"
import { starryOpal } from "./starry-opal"
import { veinedPebble } from "./veined-pebble"

export const CONCEPTS: Record<MaterialId, StoneConcept> = {
  "starry-opal": starryOpal,
  onyx,
  malachite,
  "veined-pebble": veinedPebble,
  nicolo,
  "night-opal": nightOpal,
  "mended-basalt": mendedBasalt,
  labradorite,
  "hot-crack": hotCrack,
}
