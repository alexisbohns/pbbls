import { formatPublishedOn } from "@/lib/blog/posts"
import { whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"
import styles from "../blog.module.css"

/** The blog's usual ending: who made it, and when. */
export function Colophon() {
  const { byline, publishedOn } = whatADayIsMadeOf
  return (
    <footer className={styles.exColophon}>
      <p className={styles.end} aria-hidden="true">
        · · ·
      </p>
      <p className={styles.byline}>
        {byline} · <time dateTime={publishedOn}>{formatPublishedOn(publishedOn)}</time>
      </p>
    </footer>
  )
}
