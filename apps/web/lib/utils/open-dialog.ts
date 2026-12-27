/** A sheet, dialog or menu is open over the page. The detail pane, a dialog itself on a phone, is the page. */
export function isDialogOpen(): boolean {
  return document.querySelector("[role=dialog]:not([data-detail]), [role=alertdialog], [role=menu]") !== null
}
