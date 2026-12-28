type Press = Pick<MouseEvent, "button" | "metaKey" | "ctrlKey" | "shiftKey" | "target">

/** Where a plain press on a link of the app leads. Null for anything else: another site, a new tab, no link. */
export function inAppLinkHref(event: Press): string | null {
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) return null
  const link = event.target instanceof Element ? event.target.closest("a[href]") : null
  const href = link?.getAttribute("href")
  return href?.startsWith("/") && !href.startsWith("//") ? href : null
}
