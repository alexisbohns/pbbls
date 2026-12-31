/**
 * The web's themes as they resolve in the browser, read from `globals.css` and
 * the generated `m3-theme.css`, for the contrast gate. Covers what those two
 * files use: hex, `oklch()` without alpha, and `var()`.
 */
import type { Rgb } from "./contrast"

export type ThemeVars = Record<string, string>
export type WebTheme = { name: string; dark: boolean; vars: ThemeVars }

type Block = { selectors: string[]; vars: ThemeVars }

export const COLOR_WORLD_CLASSES = ["blush-quartz", "stoic-rock", "cave-pigment", "dusk-stone", "moss-pool"] as const

function parseBlocks(css: string): Block[] {
  const bare = css.replace(/\/\*[\s\S]*?\*\//g, "").replace(/url\("[^"]*"\)/g, "none")
  return [...bare.matchAll(/(?:^|\n)([^\n{}@][^{}]*?)\s*\{([^{}]*)\}/g)].map(([, selector, body]) => ({
    selectors: selector.trim().split(/\s*,\s*/),
    vars: Object.fromEntries([...body.matchAll(/(--[\w-]+)\s*:\s*([^;]+);/g)].map((m) => [m[1], m[2].trim()])),
  }))
}

/**
 * Every colour world and the M3 ground, in light and dark. The selector lists
 * are in cascade order, weakest first. The default world has no class of its
 * own: it is `:root` and `.dark`.
 */
export function webThemes(m3Css: string, globalsCss: string): WebTheme[] {
  const blocks = parseBlocks(`${m3Css}\n${globalsCss}`)
  const cascade = (selectors: string[]): ThemeVars =>
    Object.assign(
      {},
      ...selectors.flatMap((selector) => {
        const found = blocks.filter((b) => b.selectors.includes(selector))
        if (found.length === 0) throw new Error(`no CSS block for ${selector}`)
        return found.map((b) => b.vars)
      }),
    ) as ThemeVars

  const worlds = COLOR_WORLD_CLASSES.flatMap((world) => {
    const isDefault = world === "blush-quartz"
    return [
      { name: `${world} light`, dark: false, vars: cascade(isDefault ? [":root"] : [":root", `.${world}`]) },
      {
        name: `${world} dark`,
        dark: true,
        vars: cascade(isDefault ? [":root", ".dark"] : [":root", ".dark", `.${world}`, `.${world}.dark`]),
      },
    ]
  })

  return [
    ...worlds,
    { name: "m3 light", dark: false, vars: cascade([":root", ".m3", ":root.m3"]) },
    { name: "m3 dark", dark: true, vars: cascade([":root", ".dark", ".m3", ".m3.dark", ":root.m3"]) },
  ]
}

function encode(linear: number): number {
  const v = linear <= 0.0031308 ? 12.92 * linear : 1.055 * linear ** (1 / 2.4) - 0.055
  return Math.round(255 * Math.min(1, Math.max(0, v)))
}

function fromOklch(L: number, C: number, H: number): Rgb {
  const a = C * Math.cos((H * Math.PI) / 180)
  const b = C * Math.sin((H * Math.PI) / 180)
  const l = (L + 0.3963377774 * a + 0.2158037573 * b) ** 3
  const m = (L - 0.1055613458 * a - 0.0638541728 * b) ** 3
  const s = (L - 0.0894841775 * a - 1.291485548 * b) ** 3
  return [
    encode(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s),
    encode(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s),
    encode(-0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s),
  ]
}

export function themeColor(vars: ThemeVars, token: string): Rgb {
  const value = vars[`--${token}`]
  if (value === undefined) throw new Error(`no --${token}`)
  const ref = value.match(/^var\(--([\w-]+)\)$/)
  if (ref) return themeColor(vars, ref[1])
  if (/^#[0-9a-f]{6}$/i.test(value)) {
    const channel = (i: number) => parseInt(value.slice(i, i + 2), 16)
    return [channel(1), channel(3), channel(5)]
  }
  const oklch = value.match(/^oklch\(([\d.]+) ([\d.]+) ([\d.]+)\)$/)
  if (oklch) return fromOklch(Number(oklch[1]), Number(oklch[2]), Number(oklch[3]))
  throw new Error(`--${token}: cannot read "${value}"`)
}

/** `ink` laid over `ground` at `alpha`, as the browser composites `bg-primary/10`. */
export function composite(ink: Rgb, ground: Rgb, alpha: number): Rgb {
  const channel = (i: 0 | 1 | 2) => Math.round(ink[i] * alpha + ground[i] * (1 - alpha))
  return [channel(0), channel(1), channel(2)]
}
