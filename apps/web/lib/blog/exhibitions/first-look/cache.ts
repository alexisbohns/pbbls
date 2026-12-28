/** What is remembered under `key`, made on the first call. The least recently used entry goes when there are too many. */
export function remember<V>(cache: Map<string, V>, key: string, limit: number, make: () => V, drop?: (old: V) => void): V {
  const hit = cache.get(key)
  if (hit !== undefined) {
    cache.delete(key)
    cache.set(key, hit)
    return hit
  }
  const made = make()
  cache.set(key, made)
  for (const [oldest, old] of cache) {
    if (cache.size <= limit) break
    cache.delete(oldest)
    drop?.(old)
  }
  return made
}
