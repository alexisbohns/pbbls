import type { LevelMeter } from "./recorder"
import { loudness } from "./recording"

/** How loud a stream is. Throws where it cannot be told, with nothing left open. */
export function createLevelMeter(stream: MediaStream): LevelMeter {
  const context = new AudioContext()
  const close = () => void context.close().catch((err: unknown) => console.warn("[voice] could not close the level meter", err))
  try {
    if (context.state === "suspended") context.resume().catch((err: unknown) => console.warn("[voice] no level to draw", err))
    const analyser = context.createAnalyser()
    analyser.fftSize = 512
    context.createMediaStreamSource(stream).connect(analyser)
    const samples = new Float32Array(analyser.fftSize)
    return {
      read: () => {
        analyser.getFloatTimeDomainData(samples)
        return loudness(samples)
      },
      close,
    }
  } catch (err) {
    close()
    throw err
  }
}
