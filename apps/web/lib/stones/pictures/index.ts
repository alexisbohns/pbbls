import { erasePictures, pictureStore } from "./picture-store"
import { StonePictures } from "./stone-pictures"
import { openStudio } from "./studio"

let pictures: StonePictures | null = null

/** The app's one set of pictures. Client only. */
export function stonePictures(): StonePictures {
  if (!pictures) {
    const made = new StonePictures({ openStudio, store: pictureStore })
    const follow = () => made.setPaused(document.hidden)
    document.addEventListener("visibilitychange", follow)
    follow()
    // Caught on the way down: a scroll does not bubble, and the shell scrolls <main>.
    document.addEventListener("scroll", () => made.scrolled(), { capture: true, passive: true })
    pictures = made
  }
  return pictures
}

/** Leaves no picture behind. For the end of a session. */
export async function forgetStonePictures(): Promise<void> {
  pictures?.forget()
  await erasePictures()
}
