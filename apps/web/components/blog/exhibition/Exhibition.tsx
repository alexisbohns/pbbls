import { cn } from "@/lib/utils"
import { WhatADay } from "./WhatADay"
import styles from "../blog.module.css"

/** A post that is an exhibition rather than an article, on the blog's paper. */
export function Exhibition() {
  return (
    <div className={cn(styles.page, styles.exhibition)} lang="en">
      <WhatADay />
    </div>
  )
}
