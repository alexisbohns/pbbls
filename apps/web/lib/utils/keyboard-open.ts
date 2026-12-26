/** A browser bar showing or hiding moves less than this; an on-screen keyboard moves more. */
const KEYBOARD_MIN_PX = 120

/** An on-screen keyboard only: a hardware one leaves the visible height alone. */
export function isKeyboardOpen(layoutHeight: number, visualHeight: number, textFocused: boolean): boolean {
  return textFocused && layoutHeight - visualHeight > KEYBOARD_MIN_PX
}
