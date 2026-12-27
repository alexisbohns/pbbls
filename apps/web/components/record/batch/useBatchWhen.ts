import { useMemo } from "react"
import { useLocale } from "next-intl"

const TIME: Intl.DateTimeFormatOptions = { hour: "2-digit", minute: "2-digit" }

/** How a batch says when: a day of the board, the time under a tile, both on the photo being named. */
export function useBatchWhen() {
  const locale = useLocale()
  return useMemo(() => {
    const format = (iso: string, options: Intl.DateTimeFormatOptions) =>
      new Intl.DateTimeFormat(locale, options).format(new Date(iso))
    const time = (iso: string) => format(iso, TIME)
    return {
      time,
      day: (iso: string) =>
        format(iso, {
          weekday: "long",
          day: "numeric",
          month: "long",
          year: new Date(iso).getFullYear() === new Date().getFullYear() ? undefined : "numeric",
        }),
      dayAndTime: (iso: string) =>
        `${format(iso, { weekday: "short", day: "numeric", month: "short", year: "numeric" })} · ${time(iso)}`,
    }
  }, [locale])
}
