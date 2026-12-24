import { blogImagePath } from "@/lib/blog/posts"
import { REFUSED, REFUSED_WORDS, whatADayIsMadeOf } from "@/lib/blog/posts/what-a-day-is-made-of"
import { refusedFile } from "@/lib/blog/exhibitions/still-files"
import { Section } from "./Section"
import { StillPicture } from "./StillPicture"
import styles from "../blog.module.css"

/** Three stones that were turned down, and why. */
export function SaidNo() {
  return (
    <Section id="no" title={REFUSED_WORDS.title}>
      <ul className={styles.exRefused}>
        {REFUSED.map(({ concept, title, text }) => (
          <li key={concept}>
            <StillPicture src={blogImagePath(whatADayIsMadeOf.slug, refusedFile(concept))} alt={title} />
            <h3>{title}</h3>
            <p>{text}</p>
          </li>
        ))}
      </ul>
    </Section>
  )
}
