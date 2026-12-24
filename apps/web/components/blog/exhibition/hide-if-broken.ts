/** A picture that never arrived takes no room and shows no broken mark. */
export function hideIfBroken(image: HTMLImageElement | null) {
  if (image?.complete && image.naturalWidth === 0) image.dataset.missing = "true"
}
