"use client"

import { cn } from "@/lib/utils"
import {
  ANNOTATED,
  CLOSE_VIEWS,
  CUT_WORDS,
  NAMES,
  SIGN_WORDS,
} from "@/lib/blog/posts/what-a-day-is-made-of"
import { materialFor } from "@/lib/blog/exhibitions/first-look/rule"
import type { ExhibitStone } from "@/lib/blog/exhibitions/types"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import styles from "../blog.module.css"

const describeCut = (stone: ExhibitStone) =>
  `${CUT_WORDS.viewOf} ${SIGN_WORDS[stone.glyph]} ${CUT_WORDS.cutInto} ${NAMES[materialFor(stone)].toLowerCase()}`

/** The carving: one large and named part by part, then one close view per matter. */
export function CutUpClose() {
  return (
    <Section id="cut" title={CUT_WORDS.title} text={CUT_WORDS.text}>
      <figure className={styles.exAnnotated}>
        <div className={styles.exAnnotatedView}>
          <LiveStone stone={ANNOTATED.stone} crop={ANNOTATED.crop} alt={describeCut(ANNOTATED.stone)} />
          <svg className={styles.exLeaders} viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
            {ANNOTATED.marks.map(({ part, at, badge }) => (
              <line key={part} x1={at[0]} y1={at[1]} x2={badge[0]} y2={badge[1]} />
            ))}
          </svg>
          {ANNOTATED.marks.map(({ part, at, badge }, i) => (
            <span key={part} aria-hidden="true">
              <span className={styles.exPoint} style={{ left: `${at[0]}%`, top: `${at[1]}%` }} />
              <span
                className={cn(styles.exMarkNo, styles.exMark)}
                style={{ left: `${badge[0]}%`, top: `${badge[1]}%` }}
              >
                {i + 1}
              </span>
            </span>
          ))}
        </div>
        <figcaption>
          <ol className={styles.exParts}>
            {ANNOTATED.marks.map((mark, i) => (
              <li key={mark.part}>
                <span className={styles.exMarkNo} aria-hidden="true">
                  {i + 1}
                </span>
                <span>
                  <strong>{mark.part}</strong>
                  {mark.text}
                </span>
              </li>
            ))}
          </ol>
        </figcaption>
      </figure>
      <ul className={styles.exCuts}>
        {CLOSE_VIEWS.map(({ stone, crop }) => (
          <li key={materialFor(stone) + stone.glyph + stone.polarity}>
            <LiveStone stone={stone} crop={crop} alt={describeCut(stone)} />
            <p>{NAMES[materialFor(stone)]}</p>
          </li>
        ))}
      </ul>
    </Section>
  )
}
