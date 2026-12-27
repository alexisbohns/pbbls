"use client"

import { useEffect, useRef } from "react"

/** What the two full lists do as they open: the heading takes the focus, and what is picked comes into view. */
export function useListOpening() {
  const headingRef = useRef<HTMLHeadingElement>(null)
  const bodyRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    headingRef.current?.focus({ preventScroll: true })
    const picked = bodyRef.current?.querySelector('[aria-pressed="true"]')
    ;(picked ?? headingRef.current)?.scrollIntoView({ block: "nearest" })
  }, [])

  return { headingRef, bodyRef }
}
