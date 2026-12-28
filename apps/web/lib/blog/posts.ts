import type { BlogPost } from "@/lib/blog/types"
import { blogImagePath, blogPostPath } from "@/lib/blog/paths"
import { beforeAnythingElse } from "@/lib/blog/posts/before-anything-else"
import { countingInStone } from "@/lib/blog/posts/counting-in-stone"
import { cutByOneHand } from "@/lib/blog/posts/cut-by-one-hand"
import { cutFromOneStone } from "@/lib/blog/posts/cut-from-one-stone"
import { inOneVoice } from "@/lib/blog/posts/in-one-voice"
import { oneStoneAtATime } from "@/lib/blog/posts/one-stone-at-a-time"
import { redrawingTheWeek } from "@/lib/blog/posts/redrawing-the-week"
import { setInStone } from "@/lib/blog/posts/set-in-stone"
import { whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"

export { blogImagePath, blogPostPath }

/** Every published post, newest first. */
export const BLOG_POSTS: readonly BlogPost[] = [
  cutByOneHand,
  oneStoneAtATime,
  whatADayIsMadeOf,
  beforeAnythingElse,
  inOneVoice,
  cutFromOneStone,
  setInStone,
  countingInStone,
  redrawingTheWeek,
]

export function getBlogPost(slug: string): BlogPost | undefined {
  return BLOG_POSTS.find((post) => post.slug === slug)
}

/**
 * A `YYYY-MM-DD` publication day as the blog prints it: "23 October 2026".
 * Formatted in UTC so the day never shifts with the reader's timezone.
 */
export function formatPublishedOn(day: string): string {
  return new Intl.DateTimeFormat("en-GB", {
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  }).format(new Date(`${day}T00:00:00Z`))
}
