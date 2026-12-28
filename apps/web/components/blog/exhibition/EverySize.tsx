"use client"

import type { CSSProperties } from "react"
import { describeStone, SIZE_STONE, SIZE_WORDS, SIZES_PX } from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import styles from "../blog.module.css"

/** The same stone at five sizes, standing on one line. */
export function EverySize() {
  const name = describeStone(materialFor(SIZE_STONE), SIZE_STONE)
  return (
    <Section id="sizes" title={SIZE_WORDS.title} text={SIZE_WORDS.text}>
      <ul className={styles.exRuler}>
        {SIZES_PX.map((px) => (
          <li key={px} style={{ "--s": `${px}px` } as CSSProperties}>
            <LiveStone stone={SIZE_STONE} alt={`${name}, ${px} ${SIZE_WORDS.unit}`} />
            <span>{px}</span>
          </li>
        ))}
      </ul>
    </Section>
  )
}
