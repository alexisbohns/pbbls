/** A browser bar showing or hiding moves less than this; an on-screen keyboard moves more. */
const KEYBOARD_MIN_PX = 120

/** An on-screen keyboard only: a hardware one leaves the visible height alone. */
export function isKeyboardOpen(layoutHeight: number, visualHeight: number, textFocused: boolean): boolean {
  return textFocused && layoutHeight - visualHeight > KEYBOARD_MIN_PX
}

/**
 * How far above the bottom of the layout viewport the keyboard reaches, or null
 * with none. `viewport` is the visual one.
 */
export function keyboardInset(
  layoutHeight: number,
  viewport: { height: number; offsetTop: number; scale: number },
  textFocused: boolean,
): number | null {
  // Times the scale: a pinch zoom shrinks the visible height too.
  if (!isKeyboardOpen(layoutHeight, viewport.height * viewport.scale, textFocused)) return null
  return Math.max(0, Math.round(layoutHeight - viewport.height - viewport.offsetTop))
}
