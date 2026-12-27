/** A browser bar showing or hiding moves less than this; an on-screen keyboard moves more. */
const KEYBOARD_MIN_PX = 120

/** An on-screen keyboard only: a hardware one leaves the visible height alone. */
export function isKeyboardOpen(layoutHeight: number, visualHeight: number, textFocused: boolean): boolean {
  return textFocused && layoutHeight - visualHeight > KEYBOARD_MIN_PX
}

/**
 * How far above the bottom of the layout viewport the keyboard reaches, or null
 * with none. `viewport` is the visual one, `leftOut` what it wrongly counts as
 * in sight.
 */
export function keyboardInset(
  layoutHeight: number,
  viewport: { height: number; offsetTop: number; scale: number },
  textFocused: boolean,
  leftOut = 0,
): number | null {
  // Times the scale: a pinch zoom shrinks the visible height too.
  if (!isKeyboardOpen(layoutHeight, viewport.height * viewport.scale, textFocused)) return null
  return Math.max(0, Math.round(layoutHeight - viewport.height - viewport.offsetTop + leftOut))
}

/** Room kept above a field brought back into view, for the phone's status bar and the focus ring. */
const REVEAL_ROOM = 72

/**
 * How far to scroll back for a field that ended up above the visible part of the
 * page; 0 when it is in sight. A long text whose end is in sight stays: the
 * caret is more likely there than on its first line.
 */
export function hiddenAbove(
  field: { top: number; bottom: number },
  viewport: { height: number; offsetTop: number },
): number {
  const top = field.top - viewport.offsetTop
  if (top >= 0 || field.bottom - viewport.offsetTop > REVEAL_ROOM) return 0
  return Math.min(REVEAL_ROOM, viewport.height / 4) - top
}
