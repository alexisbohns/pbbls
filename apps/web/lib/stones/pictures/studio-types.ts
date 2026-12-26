import type { PictureJob } from "./picture-key"

/** A file that can be kept, or bare pixels where the browser spoils files (see `painter.ts`). */
export type StoneImage = Blob | ImageBitmap

/** Something that draws stones, one at a time. */
export interface Studio {
  /** Throws `StudioLost` when it can draw nothing more, any other error when this stone alone fails. */
  paint: (job: PictureJob) => Promise<StoneImage>
  /** Gives back all its memory. */
  close: () => void
}

/** The browser took the drawing context away. Another studio may work. */
export class StudioLost extends Error {}

/** Null when this browser cannot draw stones at all. Throws when it may later (no network yet). */
export type OpenStudio = () => Promise<Studio | null>
