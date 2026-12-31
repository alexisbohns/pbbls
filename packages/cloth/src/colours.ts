/** Every colour of the cloth: the appendix of the design, and the paper the sand is made for. */
import type { RGB, ThreadSet } from "./types"

interface Cloth {
  cloth: { dark: RGB; light: RGB }
  thread: RGB
  /** The share of the thread's colour that sews the names: darker by day, so that they can be read. */
  names: number
  /** The stitches that hold the hem. */
  hem: RGB
  /**
   * The month card's paper, the app's `stock`. The sand's layer is worked out
   * against it, and is only right on it.
   */
  paper: RGB
}

/** The cotton of the bands and tongues. */
export const CLOTH: { day: Cloth; night: Cloth } = {
  day: {
    cloth: { dark: [233, 223, 203], light: [248, 241, 227] },
    thread: [82, 104, 150],
    names: 0.72,
    hem: [206, 190, 160],
    paper: [255, 255, 255],
  },
  night: {
    cloth: { dark: [44, 43, 46], light: [68, 67, 71] },
    thread: [232, 221, 200],
    names: 1,
    hem: [128, 125, 124],
    paper: [27, 27, 30],
  },
}

/** The nine sets of three threads a patch is sewn with. */
export const THREAD_SETS: Record<ThreadSet, { cloth: RGB; border: RGB; drawing: RGB }> = {
  garance: { cloth: [152, 54, 46], border: [238, 224, 198], drawing: [247, 240, 224] },
  sapin: { cloth: [44, 76, 64], border: [216, 172, 88], drawing: [245, 238, 219] },
  nuit: { cloth: [40, 53, 86], border: [218, 150, 96], drawing: [245, 238, 219] },
  ocre: { cloth: [210, 156, 70], border: [70, 48, 38], drawing: [60, 42, 36] },
  prune: { cloth: [98, 58, 86], border: [228, 172, 152], drawing: [246, 230, 214] },
  ecru: { cloth: [241, 232, 211], border: [40, 53, 86], drawing: [152, 54, 46] },
  ciel: { cloth: [134, 166, 182], border: [246, 239, 222], drawing: [36, 50, 76] },
  rose: { cloth: [230, 180, 172], border: [122, 50, 62], drawing: [122, 50, 62] },
  encre: { cloth: [44, 42, 46], border: [198, 96, 68], drawing: [234, 204, 156] },
}
