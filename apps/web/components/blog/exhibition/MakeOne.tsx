"use client"

import { BRIGHT_EMOTIONS, EMOTIONS, INTENSITIES, materialFor, POLARITIES } from "@/lib/blog/exhibitions/first-look/rule"
import { GLYPHS } from "@/lib/blog/exhibitions/first-look/data/glyphs"
import { PALETTES } from "@/lib/blog/exhibitions/first-look/data/palettes"
import type { Emotion, GlyphName } from "@/lib/blog/exhibitions/first-look/types"
import {
  describeStone,
  EMOTION_WORDS,
  MAKE_SIGNS,
  MAKE_WORDS,
  NAMES,
  SIGN_WORDS,
  STRENGTH_WORDS,
} from "@/lib/blog/posts/what-a-day-is-made-of"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import { madeStone, stillOfKind, type Choice } from "@/lib/blog/exhibitions/what-a-day-text"
import { SignMark } from "./SignMark"
import { usePageStones } from "./usePageStones"
import styles from "../blog.module.css"

const MOST = 3
const BRIGHT_FIRST: readonly Emotion[] = [...BRIGHT_EMOTIONS, ...EMOTIONS.filter((e) => !BRIGHT_EMOTIONS.includes(e))]

/** Four questions about one moment, and the stone they give, kept in sight. */
export function MakeOne() {
  const { made, make } = usePageStones()
  const material = materialFor(made)
  const set = (change: Partial<Choice>) => make(madeStone({ ...made, ...change }))
  const feel = (emotion: Emotion, on: boolean) => {
    const emotions = on ? [...made.emotions, emotion].slice(0, MOST) : made.emotions.filter((e) => e !== emotion)
    if (emotions.length) set({ emotions })
  }

  return (
    <Section id="make" className={styles.exNeedsScript} title={MAKE_WORDS.title} text={MAKE_WORDS.text}>
      <div className={styles.exMake}>
        <div className={styles.exMade}>
          <div className={cn(styles.exSlot, styles.exMadeSlot)} data-size={made.size}>
            <LiveStone
              className={styles.exSized}
              stone={made}
              still={stillOfKind(made)}
              alt={`${MAKE_WORDS.stone}: ${describeStone(material, made)}`}
            />
          </div>
          <div aria-live="polite" className={styles.exMadeWords}>
            <h3>{NAMES[material]}</h3>
            <p>{MAKE_WORDS.reasons[material]}</p>
          </div>
        </div>
        <form className={styles.exForm} onSubmit={(event) => event.preventDefault()}>
          <fieldset>
            <legend>{MAKE_WORDS.was}</legend>
            {POLARITIES.map((polarity) => (
              <label key={polarity} className={styles.exChoice}>
                <input type="radio" name="moment" checked={made.polarity === polarity} onChange={() => set({ polarity })} />
                <span>{MAKE_WORDS.moments[polarity]}</span>
              </label>
            ))}
          </fieldset>
          <fieldset aria-describedby="make-felt-hint">
            <legend>{MAKE_WORDS.felt}</legend>
            <p id="make-felt-hint" className={styles.exFormHint}>
              {MAKE_WORDS.feltHint}
            </p>
            {BRIGHT_FIRST.map((emotion) => {
              const order = made.emotions.indexOf(emotion)
              const on = order >= 0
              return (
                <label key={emotion} className={styles.exChoice}>
                  <input
                    type="checkbox"
                    checked={on}
                    disabled={on ? made.emotions.length === 1 : made.emotions.length === MOST}
                    onChange={(event) => feel(emotion, event.target.checked)}
                  />
                  <span>
                    <i className={styles.exDot} style={{ background: PALETTES[emotion][0] }} aria-hidden="true" />
                    {EMOTION_WORDS[emotion]}
                    {order === 0 && made.emotions.length > 1 && (
                      <small className={styles.exColourMark}>{MAKE_WORDS.colourMark}</small>
                    )}
                  </span>
                </label>
              )
            })}
          </fieldset>
          <fieldset>
            <legend>{MAKE_WORDS.mattered}</legend>
            {INTENSITIES.map((size) => (
              <label key={size} className={styles.exChoice}>
                <input type="radio" name="size" checked={made.size === size} onChange={() => set({ size })} />
                <span>{STRENGTH_WORDS[size]}</span>
              </label>
            ))}
          </fieldset>
          <fieldset className={styles.exSigns}>
            <legend>{MAKE_WORDS.sign}</legend>
            {MAKE_SIGNS.map((glyph: GlyphName) => (
              <label key={glyph} className={styles.exChoice}>
                <input type="radio" name="sign" checked={made.glyph === glyph} onChange={() => set({ glyph })} />
                <span>
                  <SignMark strokes={GLYPHS[glyph]} />
                  {SIGN_WORDS[glyph]}
                </span>
              </label>
            ))}
          </fieldset>
        </form>
      </div>
    </Section>
  )
}
