import { describe, expect, it } from "vitest"
import { formatDate } from "@/lib/i18n/format"
import { sinceOptions } from "./since"

const since = (at: string, locale: string) => formatDate(at, locale, sinceOptions(at, new Date("2026-12-27T12:00:00Z")))

describe("sinceOptions", () => {
  it("says the month, and the year when it is another one", () => {
    expect(since("2026-10-04T09:00:00Z", "fr")).toBe("octobre")
    expect(since("2025-10-04T09:00:00Z", "fr")).toBe("octobre 2025")
    expect(since("2025-10-04T09:00:00Z", "en")).toBe("October 2025")
  })

  it("reads the year where the reader is", () => {
    // New Year in Paris already.
    expect(since("2025-12-31T23:30:00Z", "fr")).toBe("janvier")
  })
})
