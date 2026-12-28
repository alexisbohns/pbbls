/** "October", with its year when it is not this one: for "Connected since…". */
export function sinceOptions(connectedAt: string, now: Date): Intl.DateTimeFormatOptions {
  const thisYear = new Date(connectedAt).getFullYear() === now.getFullYear()
  return { month: "long", ...(!thisYear && { year: "numeric" }) }
}
