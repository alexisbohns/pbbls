import { describe, expect, it, vi } from "vitest"
import { createSheetEntry } from "./sheet-entry"

/** A tab's entries. A traversal's popstate waits, as in a browser. */
function tab() {
  const entries: unknown[] = [{ page: "path" }, { page: "moment" }]
  let at = 1
  const pending: unknown[] = []
  const port = {
    get state() {
      return entries[at]
    },
    get length() {
      return entries.length
    },
    pushState: (state: unknown) => {
      entries.splice(at + 1, entries.length, state)
      at += 1
    },
    replaceState: (state: unknown) => {
      entries[at] = state
    },
    back: () => port.go(-1),
    go: (by = 0) => {
      at += by
      pending.push(entries[at])
    },
  }
  return { port, at: () => at, pending, path: () => (at === 0 ? "/path" : "/pebble/1") }
}

function sheet(stays: () => boolean) {
  const page = tab()
  const entry = createSheetEntry(() => page.port, page.path)
  const onBack = vi.fn(stays)
  const settle = () => {
    while (page.pending.length > 0) entry.pop(page.pending.shift(), onBack)
  }
  return { ...page, entry, onBack, settle }
}

describe("the sheet's history entry", () => {
  it("closes the sheet on Back, and stays on the page", () => {
    const s = sheet(() => false)
    s.entry.open()
    expect(s.at()).toBe(2)
    s.port.back()
    s.settle()
    expect(s.onBack).toHaveBeenCalledOnce()
    s.entry.close()
    s.settle()
    expect(s.at()).toBe(1)
  })

  it("undoes a Back that has to ask, then goes with the sheet", () => {
    const s = sheet(() => true)
    s.entry.open()
    s.port.back()
    s.settle()
    expect(s.at()).toBe(2)
    s.port.back()
    s.settle()
    expect(s.onBack).toHaveBeenCalledTimes(2)
    s.entry.close()
    s.settle()
    expect(s.at()).toBe(1)
    expect(s.onBack).toHaveBeenCalledTimes(2)
  })

  it("leaves no entry when the sheet closes before the way back has landed", () => {
    const s = sheet(() => true)
    s.entry.open()
    s.port.back()
    s.entry.pop(s.pending.shift(), s.onBack)
    s.entry.close()
    s.settle()
    expect(s.at()).toBe(1)
  })

  it("can be opened again", () => {
    const s = sheet(() => false)
    for (let i = 0; i < 2; i++) {
      s.entry.open()
      s.entry.open()
      expect(s.at()).toBe(2)
      s.entry.close()
      s.settle()
      expect(s.at()).toBe(1)
    }
  })

  it("does not call back a tab that went further than the page", () => {
    const s = sheet(() => true)
    s.entry.open()
    s.port.go(-2)
    s.settle()
    expect(s.onBack).not.toHaveBeenCalled()
    expect(s.at()).toBe(0)
  })
})
