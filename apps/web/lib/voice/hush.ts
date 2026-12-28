/** Every voice on the page that may be sounding: a recording must not record it. */
const players = new Set<() => void>()

export function registerPlayer(pause: () => void): () => void {
  players.add(pause)
  return () => {
    players.delete(pause)
  }
}

export function hushVoices(): void {
  players.forEach((pause) => pause())
}
