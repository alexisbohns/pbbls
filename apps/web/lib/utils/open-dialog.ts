const OPEN = ["[role=dialog]:not([data-detail])", "[role=alertdialog]", "[role=menu]"]
  .map((role) => `${role}:not([data-closed])`)
  .join(", ")

/** A sheet, dialog or menu is open over the page, not closing. The detail pane, a dialog itself on a phone, is the page. */
export function isDialogOpen(): boolean {
  return document.querySelector(OPEN) !== null
}
