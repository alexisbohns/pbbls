export type Point = { x: number; y: number }

/** Shorter than this, a finger only slipped. */
const SWIPE_MIN_PX = 48

/** The vertical swipe a finger made from `start` to `end`, or null for a tap, a slip or a move sideways. */
export function swipeOf(start: Point, end: Point): "up" | "down" | null {
  const dx = Math.abs(end.x - start.x)
  const dy = end.y - start.y
  if (Math.abs(dy) < SWIPE_MIN_PX || dx >= Math.abs(dy)) return null
  return dy < 0 ? "up" : "down"
}

/** Whether a finger moving this way still has content of the box to scroll. */
export function scrollsWith(
  { scrollTop, scrollHeight, clientHeight }: Pick<Element, "scrollTop" | "scrollHeight" | "clientHeight">,
  finger: "up" | "down",
): boolean {
  return finger === "down" ? scrollTop > 1 : scrollHeight - clientHeight - scrollTop > 1
}
