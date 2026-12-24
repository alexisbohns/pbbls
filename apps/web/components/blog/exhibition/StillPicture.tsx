"use client"

import { hideIfBroken } from "./hide-if-broken"
import styles from "../blog.module.css"

/** A stone the page can only show as a picture. */
export function StillPicture({ src, alt }: { src: string; alt: string }) {
  return (
    <span className={styles.exStone}>
      {/* A transparent picture already drawn at its size: nothing for an optimiser to do. */}
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        ref={hideIfBroken}
        className={styles.exStill}
        src={src}
        alt={alt}
        loading="lazy"
        decoding="async"
        onError={(event) => {
          event.currentTarget.dataset.missing = "true"
        }}
      />
    </span>
  )
}
