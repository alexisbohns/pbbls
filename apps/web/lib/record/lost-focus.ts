/** The control that had the focus is gone: its replacement takes it. Never from a field or anything else. */
export function focusIfLost(
  doc: { activeElement: unknown; body: unknown },
  target: { focus(options: { preventScroll: boolean }): void } | null | undefined,
): void {
  if (doc.activeElement === null || doc.activeElement === doc.body) target?.focus({ preventScroll: true })
}
