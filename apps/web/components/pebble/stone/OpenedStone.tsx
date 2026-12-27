"use client"

import { motion, useReducedMotion } from "framer-motion"
import { cn } from "@/lib/utils"
import { MomentStone, type MomentStoneProps } from "./MomentStone"

/**
 * A moment's stone shown alone, on its page and at the end of the flow: it
 * springs in, and its light follows the pointer (N10). A moment that is not a
 * pebble yet is its outline, still.
 */
export function OpenedStone({ moment, displayed, className }: Pick<MomentStoneProps, "moment" | "displayed" | "className">) {
  const still = useReducedMotion()
  if (!moment.pebble) return <MomentStone moment={moment} displayed={displayed} className={className} />

  return (
    <div className={cn("flex-none", className)} style={{ width: displayed, height: displayed }}>
      <motion.div
        initial={still ? false : { scale: 0.6, opacity: 0 }}
        animate={{ scale: 1, opacity: 1 }}
        transition={{ type: "spring", duration: 0.42, bounce: 0.3 }}
      >
        <MomentStone moment={moment} displayed={displayed} lit />
      </motion.div>
    </div>
  )
}
