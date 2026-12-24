"use client"

import { LAYER_STONE, LAYER_WORDS, LAYERS } from "@/lib/blog/posts/what-a-day-is-made-of"
import { cn } from "@/lib/utils"
import { LiveStone } from "./LiveStone"
import { Section } from "./Section"
import { useLayerPlay } from "./useLayerPlay"
import styles from "../blog.module.css"

const LAST = LAYERS.length - 1

/** One starry opal built in eight steps, chosen by thumbnail, slider or played through. */
export function Layers() {
  const { stage, choose, play } = useLayerPlay(LAST)
  const at = Math.round(stage)
  const [word, of] = LAYER_WORDS.count
  return (
    <Section id="layers" title={LAYER_WORDS.title} text={LAYER_WORDS.text}>
      <div className={styles.exBench}>
        <LiveStone
          className={styles.exBenchStone}
          stone={LAYER_STONE}
          stage={stage}
          alt={`${word} ${at + 1} ${of} ${LAYERS.length}: ${LAYERS[at].name}`}
        />
        <div className={styles.exBenchWords}>
          <p className={styles.exCount}>
            {word} {at + 1} {of} {LAYERS.length}
          </p>
          <h3 className={styles.exLayerName}>{LAYERS[at].name}</h3>
          <p className={styles.exLayerText}>{LAYERS[at].text}</p>
          <input
            className={cn(styles.exRange, styles.exNeedsScript)}
            type="range"
            min={0}
            max={LAST}
            step={1}
            value={at}
            aria-label={LAYER_WORDS.range}
            aria-valuetext={LAYERS[at].name}
            onChange={(event) => choose(Number(event.target.value))}
          />
          <button type="button" className={cn(styles.exButton, styles.exNeedsScript)} onClick={play}>
            {LAYER_WORDS.play}
          </button>
        </div>
      </div>
      <ol className={styles.exSteps} aria-label={LAYER_WORDS.list}>
        {LAYERS.map(({ name, crop }, i) => (
          <li key={name}>
            <button type="button" className={styles.exStep} aria-pressed={i === at} onClick={() => choose(i)}>
              <LiveStone className={styles.exThumb} stone={LAYER_STONE} stage={i} crop={crop} follow="none" />
              <span>{name}</span>
            </button>
          </li>
        ))}
      </ol>
    </Section>
  )
}
