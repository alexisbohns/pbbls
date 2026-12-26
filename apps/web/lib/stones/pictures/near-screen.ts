/** Told when an element comes near the screen, and when it goes away. One observer for each scrolling area. */
type Listener = (near: boolean) => void

const MARGIN = "800px 0px"
const observers = new Map<Element | null, { observer: IntersectionObserver; listeners: Map<Element, Listener> }>()

/**
 * The element the page scrolls in: the app's shell scrolls <main>, not the
 * window, and an observer's margin only reaches past its root. A strip that
 * scrolls sideways says "auto" for its height too, and is passed over.
 */
function scrollerOf(element: Element): Element | null {
  for (let node = element.parentElement; node; node = node.parentElement) {
    const { overflowY } = getComputedStyle(node)
    if (overflowY === "auto" || overflowY === "scroll") {
      const sideways = node.scrollWidth > node.clientWidth && node.scrollHeight <= node.clientHeight
      if (!sideways) return node
    }
  }
  return null
}

export function watchNearScreen(element: Element, listener: Listener): () => void {
  const root = scrollerOf(element)
  let watched = observers.get(root)
  if (!watched) {
    const listeners = new Map<Element, Listener>()
    const observer = new IntersectionObserver(
      (seen) => {
        for (const { target, isIntersecting } of seen) listeners.get(target)?.(isIntersecting)
      },
      { root, rootMargin: MARGIN },
    )
    watched = { observer, listeners }
    observers.set(root, watched)
  }
  const { observer, listeners } = watched
  listeners.set(element, listener)
  observer.observe(element)
  return () => {
    listeners.delete(element)
    observer.unobserve(element)
    if (listeners.size) return
    observer.disconnect()
    observers.delete(root)
  }
}
