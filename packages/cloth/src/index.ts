/**
 * The sand, the cotton, the thread and the patch, drawn in code. Nothing runs at
 * rest. Safe to import from server code: only `ClothRenderer.create` needs a
 * browser.
 */
export { linesOf } from "./letters"
export { planOf, type Look, type Plan } from "./plan"
export { ClothRenderer, type WriteNames } from "./renderer"
export { ringOf } from "./ring"
export { rowOf, stopsOf } from "./row"
export { TONGUES } from "./tongue"
export type { Band, Drawing, Ground, Mark, Name, Patch, Piece, RGB, RingPebble, Sand, Shape, ThreadSet, Tongue } from "./types"
export { CLOTH_VERSION } from "./version"
