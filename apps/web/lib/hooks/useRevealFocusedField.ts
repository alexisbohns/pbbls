"use client"

import { useEffect } from "react"
import { hiddenAbove } from "@/lib/utils/keyboard-open"

/** Safari's own scroll to the field has ended by then. */
const SETTLED_MS = 350

/**
 * Brings the focused field back when the keyboard opens. Safari scrolls to where
 * the field was; a page that folds for the keyboard has moved it up since, and
 * it would stay out of sight until the first letter.
 */
export function useRevealFocusedField(keyboardOpen: boolean) {
  useEffect(() => {
    if (!keyboardOpen) return
    const timer = setTimeout(() => {
      const field = document.activeElement
      const viewport = window.visualViewport
      if (!field || field === document.body || !viewport) return
      const hidden = hiddenAbove(field.getBoundingClientRect().top, viewport.offsetTop)
      if (hidden > 0) window.scrollBy(0, -hidden)
    }, SETTLED_MS)
    return () => clearTimeout(timer)
  }, [keyboardOpen])
}
