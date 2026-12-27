"use client"

import { useSyncExternalStore } from "react"
import { keyboardInset } from "@/lib/utils/keyboard-open"

const CLOSED = -1

/** Inputs that open no keyboard. */
const KEYLESS = ["button", "checkbox", "color", "file", "hidden", "image", "radio", "range", "reset", "submit"]

function isTextField(element: Element | null): boolean {
  if (element instanceof HTMLTextAreaElement) return true
  if (element instanceof HTMLInputElement) return !KEYLESS.includes(element.type)
  return element instanceof HTMLElement && element.isContentEditable
}

function subscribe(callback: () => void): () => void {
  const viewport = window.visualViewport
  if (!viewport) return () => {}
  viewport.addEventListener("resize", callback)
  viewport.addEventListener("scroll", callback)
  document.addEventListener("focusin", callback)
  document.addEventListener("focusout", callback)
  return () => {
    viewport.removeEventListener("resize", callback)
    viewport.removeEventListener("scroll", callback)
    document.removeEventListener("focusin", callback)
    document.removeEventListener("focusout", callback)
  }
}

/** The tallest bottom safe area seen: the system's navigation bar. */
let navigationBar = 0

/**
 * Chrome on Android draws the page under the navigation bar. With the keyboard
 * up, its visual viewport leaves that bar's height out, though the safe area
 * drops to 0: the keyboard stands that much higher than it says.
 */
function leftOutByChrome(): number {
  if (!/Android/.test(navigator.userAgent)) return 0
  const safeArea = parseFloat(getComputedStyle(document.documentElement).getPropertyValue("--safe-area-bottom")) || 0
  navigationBar = Math.max(navigationBar, safeArea)
  return navigationBar - safeArea
}

/** A number, so the snapshot stays the same while nothing moves. */
function getInset(): number {
  const viewport = window.visualViewport
  if (!viewport) return CLOSED
  const layoutHeight = document.documentElement.clientHeight
  return keyboardInset(layoutHeight, viewport, isTextField(document.activeElement), leftOutByChrome()) ?? CLOSED
}

const getServerInset = () => CLOSED

/**
 * Whether an on-screen keyboard is up, and how far above the bottom of the
 * layout viewport it reaches. Closed on the server, and where the browser has
 * no `visualViewport`.
 */
export function useKeyboardOpen(): { open: boolean; inset: number } {
  const inset = useSyncExternalStore(subscribe, getInset, getServerInset)
  return inset === CLOSED ? { open: false, inset: 0 } : { open: true, inset }
}
