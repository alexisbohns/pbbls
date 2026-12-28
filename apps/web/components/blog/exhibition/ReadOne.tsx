"use client"

import {
  describeStone,
  NAMES,
  READ_WORDS,
} from "@/lib/blog/posts/what-a-day-is-made-of"
import { sentenceOf } from "@/lib/blog/exhibitions/what-a-day-text"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { usePageStones } from "./usePageStones"
import styles from "../blog.module.css"

/** One stone, large, with the rule read off it. A stone of the opening lands here. */
export function ReadOne() {
  const { looked } = usePageStones()
  const material = materialFor(looked)
  return (
    <section className={styles.exRead} id="read-one" tabIndex={-1} aria-labelledby="read-one-title">
      <div className={styles.exReadWords}>
        <h2 className={styles.exH2} id="read-one-title">
          {READ_WORDS.title}
        </h2>
        <div aria-live="polite">
          <p className={styles.exReadName}>{NAMES[material]}</p>
          <p className={styles.exReadSentence}>{sentenceOf(looked)}</p>
        </div>
      </div>
      {/* The slot keeps its size; the stone in it is as large as the moment was strong. */}
      <div className={cn(styles.exSlot, styles.exReadSlot)} data-size={looked.size}>
        <LiveStone className={styles.exSized} stone={looked} alt={describeStone(material, looked)} />
      </div>
    </section>
  )
}
