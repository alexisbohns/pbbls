/** A sign's strokes as a small drawing, for the button that chooses it. */
export function SignMark({ strokes }: { strokes: ReadonlyArray<ReadonlyArray<readonly [number, number]>> }) {
  const points = strokes.flat()
  const xs = points.map(([x]) => x)
  const ys = points.map(([, y]) => y)
  const [left, right, top, bottom] = [Math.min(...xs), Math.max(...xs), Math.min(...ys), Math.max(...ys)]
  const side = Math.max(right - left, bottom - top) * 1.16
  return (
    <svg viewBox={`${(left + right - side) / 2} ${(top + bottom - side) / 2} ${side} ${side}`} aria-hidden="true">
      {strokes.map((stroke, i) => (
        <path key={i} d={`M${stroke.map(([x, y]) => `${x.toFixed(1)} ${y.toFixed(1)}`).join("L")}`} />
      ))}
    </svg>
  )
}
