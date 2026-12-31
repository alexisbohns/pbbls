// @vitest-environment jsdom
import { act, createElement } from "react"
import { createRoot, type Root } from "react-dom/client"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { TopBar } from "@/components/layout/TopBar"
import { SidebarProvider } from "@/components/ui/sidebar"

Reflect.set(globalThis, "IS_REACT_ACT_ENVIRONMENT", true)

describe("TopBar sign out", () => {
  let root: Root | null = null
  let container: HTMLElement | null = null
  const submitted: { action: string | null; method: string; connected: boolean }[] = []

  // jsdom does not navigate, so the submit event is where a sign-out ends here.
  function recordSubmit(event: Event) {
    event.preventDefault()
    const form = event.target
    if (!(form instanceof HTMLFormElement)) return
    submitted.push({
      action: form.getAttribute("action"),
      method: form.method,
      connected: form.isConnected,
    })
  }

  beforeEach(async () => {
    // The sidebar asks for the viewport width, which jsdom does not implement.
    vi.stubGlobal("matchMedia", () => ({
      matches: false,
      addEventListener: () => {},
      removeEventListener: () => {},
    }))
    submitted.length = 0
    document.addEventListener("submit", recordSubmit)
    container = document.createElement("div")
    document.body.appendChild(container)
    root = createRoot(container)
    await act(async () => {
      root?.render(
        createElement(SidebarProvider, null, createElement(TopBar, { email: "admin@example.com" })),
      )
    })
  })

  afterEach(async () => {
    await act(async () => root?.unmount())
    container?.remove()
    document.removeEventListener("submit", recordSubmit)
    vi.unstubAllGlobals()
  })

  const settle = () => new Promise((resolve) => setTimeout(resolve, 50))

  async function openMenu() {
    const trigger = document.querySelector<HTMLElement>("[data-slot=dropdown-menu-trigger]")
    if (!trigger) throw new Error("menu trigger not rendered")
    await act(async () => {
      trigger.click()
      await settle()
    })
    const item = document.querySelector<HTMLElement>("[role=menuitem]")
    if (!item) throw new Error("menu did not open")
    expect(item.textContent).toBe("Sign out")
    return item
  }

  const signOut = [{ action: "/auth/signout", method: "post", connected: true }]

  it("posts the sign-out form on click", async () => {
    const item = await openMenu()
    await act(async () => {
      item.click()
      await settle()
    })
    expect(submitted).toEqual(signOut)
  })

  it.each(["Enter", " "])("posts the sign-out form on the %j key", async (key) => {
    const item = await openMenu()
    await act(async () => {
      item.focus()
      await settle()
    })
    await act(async () => {
      item.dispatchEvent(new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true }))
      item.dispatchEvent(new KeyboardEvent("keyup", { key, bubbles: true, cancelable: true }))
      await settle()
    })
    expect(submitted).toEqual(signOut)
  })
})
