import type { ReactNode } from "react"
import { cn } from "@/lib/utils"
import styles from "../blog.module.css"

/** One part of the exhibition: its title and words stacked at the left, then what they speak of. */
export function Section({
  id,
  title,
  text,
  className,
  children,
}: {
  id: string
  title: string
  text?: string
  className?: string
  children: ReactNode
}) {
  return (
    <section className={cn(styles.exSection, className)} aria-labelledby={`${id}-title`}>
      <div className={styles.exHead}>
        <h2 className={styles.exH2} id={`${id}-title`}>
          {title}
        </h2>
        {text && <p className={styles.exText}>{text}</p>}
      </div>
      {children}
    </section>
  )
}
