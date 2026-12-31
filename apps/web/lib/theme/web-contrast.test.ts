import { readFileSync } from "node:fs"
import path from "node:path"
import { fileURLToPath } from "node:url"
import { describe, expect, it } from "vitest"
import { contrastRatio, type Rgb } from "./contrast"
import { composite, themeColor, webThemes, type WebTheme } from "./web-themes"

// The text pairs components set, in every theme a visitor can get, at WCAG AA.
// A new pairing in a component gets its line here.
const webRoot = fileURLToPath(new URL("../..", import.meta.url))
const read = (file: string) => readFileSync(path.join(webRoot, file), "utf8")
const THEMES = webThemes(read("app/m3-theme.css"), read("app/globals.css"))

/** A token, or a token at an opacity over another one (`bg-primary/10` on a card). */
type Ground = string | { token: string; alpha: number | { light: number; dark: number }; over: string }
type Pair = [ink: string, ground: Ground]

const on = (ink: string, ...grounds: Ground[]): Pair[] => grounds.map((ground) => [ink, ground])
const tint = (token: string, alpha: number | { light: number; dark: number }, over: string): Ground => ({
  token,
  alpha,
  over,
})
/** Button and Badge, `destructive` variant. */
const DESTRUCTIVE_TINT = { light: 0.1, dark: 0.2 }

const PAIRS: Pair[] = [
  ...on("foreground", "background", "card", "surface", "muted"),
  ...on("muted-foreground", "background", "card", "popover", "surface", "muted"),
  ...on("primary", "background", "card", tint("primary", 0.1, "background"), tint("primary", 0.1, "card")),
  // The second ground is the hover of a link drawn as a button.
  ...on("primary-foreground", "primary", tint("primary", 0.9, "background")),
  ...on("secondary-foreground", "secondary"),
  ...on("accent-foreground", "accent"),
  ...on("card-foreground", "card"),
  ...on("popover-foreground", "popover"),
  ...on(
    "destructive",
    "background",
    "card",
    "popover",
    tint("destructive", DESTRUCTIVE_TINT, "background"),
    tint("destructive", DESTRUCTIVE_TINT, "popover"),
  ),
  ...on("destructive-foreground", tint("destructive", 0.9, "background")),
]

/** The M3 roles components set directly (`text-m3-*` on `bg-m3-*`). */
const M3_PAIRS: Pair[] = [
  ...on("m3-primary", "m3-surface-container-high", "m3-surface-container-highest"),
  ...on("m3-on-surface-variant", "m3-surface-container-highest"),
  ...on("m3-on-primary-container", "m3-primary-container"),
  ...on("m3-on-secondary-container", "m3-secondary-container"),
  ...on("m3-on-tertiary-container", "m3-tertiary-container"),
  ...on("m3-on-error-container", "m3-error-container"),
  ...on("m3-error", "m3-surface"),
]

// Known failures: the light `--primary` of four colour worlds. Raising it changes
// those worlds' brand colour, which is a design decision still to take. Each
// ratio is a floor (it may not get worse); a pair that reaches 4.5 must leave
// this table.
const KNOWN: Record<string, Record<string, number>> = {
  "blush-quartz light": {
    "primary on background": 3.33,
    "primary on card": 3.33,
    "primary on primary/10 over background": 3.01,
    "primary on primary/10 over card": 3.01,
    "primary-foreground on primary": 2.96,
    "primary-foreground on primary/90 over background": 2.59,
  },
  "cave-pigment light": {
    "primary on background": 3.18,
    "primary on card": 3.18,
    "primary on primary/10 over background": 2.86,
    "primary on primary/10 over card": 2.86,
    "primary-foreground on primary": 3.18,
    "primary-foreground on primary/90 over background": 2.79,
  },
  "dusk-stone light": {
    "primary on background": 4.13,
    "primary on card": 4.13,
    "primary on primary/10 over background": 3.69,
    "primary on primary/10 over card": 3.69,
    "primary-foreground on primary": 4.13,
    "primary-foreground on primary/90 over background": 3.48,
  },
  "moss-pool light": {
    "primary on background": 2.98,
    "primary on card": 2.98,
    "primary on primary/10 over background": 2.71,
    "primary on primary/10 over card": 2.71,
    "primary-foreground on primary": 2.98,
    "primary-foreground on primary/90 over background": 2.63,
  },
}

function groundColor(theme: WebTheme, ground: Ground): Rgb {
  if (typeof ground === "string") return themeColor(theme.vars, ground)
  const { token, alpha, over } = ground
  const opacity = typeof alpha === "number" ? alpha : theme.dark ? alpha.dark : alpha.light
  return composite(themeColor(theme.vars, token), themeColor(theme.vars, over), opacity)
}

function label([ink, ground]: Pair): string {
  if (typeof ground === "string") return `${ink} on ${ground}`
  const alpha = typeof ground.alpha === "number" ? ground.alpha * 100 : "tint"
  return `${ink} on ${ground.token}/${alpha} over ${ground.over}`
}

describe("web theme text contrast", () => {
  for (const theme of THEMES) {
    const pairs = theme.name.startsWith("m3") ? [...PAIRS, ...M3_PAIRS] : PAIRS
    for (const pair of pairs) {
      const name = label(pair)
      const floor = KNOWN[theme.name]?.[name]
      it(`${theme.name}: ${name}${floor ? " (known failure)" : ""}`, () => {
        const ratio = contrastRatio(themeColor(theme.vars, pair[0]), groundColor(theme, pair[1]))
        if (floor === undefined) {
          expect(ratio).toBeGreaterThanOrEqual(4.5)
        } else {
          expect(ratio).toBeGreaterThanOrEqual(floor)
          expect(ratio, "passes now: remove it from KNOWN").toBeLessThan(4.5)
        }
      })
    }
  }

  it("lists no known failure that no longer names a pair", () => {
    const names = new Set(PAIRS.map(label))
    for (const [theme, floors] of Object.entries(KNOWN)) {
      expect(THEMES.map((t) => t.name)).toContain(theme)
      for (const name of Object.keys(floors)) expect([...names]).toContain(name)
    }
  })
})
