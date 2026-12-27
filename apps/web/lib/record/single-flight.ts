/** While a call is running, further calls get its promise and `fn` is not run again. */
export function singleFlight<A extends unknown[], R>(fn: (...args: A) => Promise<R>): (...args: A) => Promise<R> {
  let running: Promise<R> | null = null
  return (...args) => {
    running ??= fn(...args).finally(() => {
      running = null
    })
    return running
  }
}
