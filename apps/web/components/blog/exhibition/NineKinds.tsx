"use client"

import { useState } from "react"
import { BOARD, BOARD_WORDS, describeStone, NAMES, STRENGTH_WORDS } from "@/lib/blog/posts/what-a-day-is-made-of"
import { INTENSITIES, materialFor, MIXES, POLARITIES } from "@/lib/blog/exhibitions/first-look/rule"
import type { Intensity } from "@/lib/blog/exhibitions/first-look/types"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import styles from "../blog.module.css"

/**
 * The rule as one table: the shape by row, the matter by column, three sizes in
 * each place. A narrow screen shows one size at a time, chosen above.
 */
export function NineKinds() {
  const [strength, setStrength] = useState<Intensity>("large")
  return (
    <Section id="nine" title={BOARD_WORDS.title} text={BOARD_WORDS.text}>
      <fieldset className={cn(styles.exStrength, styles.exNeedsScript)}>
        <legend>{BOARD_WORDS.toggle}</legend>
        {INTENSITIES.map((size) => (
          <label key={size} className={styles.exChoice}>
            <input type="radio" name="strength" checked={strength === size} onChange={() => setStrength(size)} />
            <span>{STRENGTH_WORDS[size]}</span>
          </label>
        ))}
      </fieldset>
      <table className={styles.exBoard} data-strength={strength} role="table">
        <thead role="rowgroup">
          <tr role="row">
            <th scope="col" role="columnheader" className={styles.exCorner}>
              <span className={styles.exSr}>{BOARD_WORDS.corner}</span>
            </th>
            {MIXES.map((mix) => (
              <th key={mix} scope="col" role="columnheader">
                <span className={styles.exColName}>{BOARD_WORDS.columns[mix][0]}</span>
                <span className={styles.exColSub}>{BOARD_WORDS.columns[mix][1]}</span>
              </th>
            ))}
          </tr>
        </thead>
        <tbody role="rowgroup">
          {POLARITIES.map((polarity) => (
            <tr key={polarity} role="row">
              <th scope="row" role="rowheader">
                <span className={styles.exColName}>{BOARD_WORDS.rows[polarity][0]}</span>
                <span className={styles.exColSub}>{BOARD_WORDS.rows[polarity][1]}</span>
              </th>
              {MIXES.map((mix) => {
                const { stones, caption, more } = BOARD[polarity][mix]
                return (
                  <td key={mix} role="cell">
                    <div className={styles.exTrio}>
                      {/* Large, medium, small: the stylesheet places them in that order. */}
                      {stones.map((stone, i) => (
                        <LiveStone
                          key={i}
                          className={styles.exBoardStone}
                          stone={stone}
                          alt={`${describeStone(materialFor(stone), stone)}, ${STRENGTH_WORDS[stone.size]}`}
                        />
                      ))}
                    </div>
                    <h3 className={styles.exName}>{NAMES[materialFor(stones[0])]}</h3>
                    <p className={styles.exCaption}>
                      {caption}
                      {more && <span className={styles.exMore}> {more}</span>}
                    </p>
                  </td>
                )
              })}
            </tr>
          ))}
        </tbody>
      </table>
      {/* A phone's columns are too narrow for the second sentence: it goes under the board. */}
      <p className={cn(styles.exAfter, styles.exMorePhone)}>
        {NAMES["labradorite"]}: {BOARD.lowlight.heavy.more}
      </p>
      <p className={styles.exAfter}>{BOARD_WORDS.note}</p>
    </Section>
  )
}
