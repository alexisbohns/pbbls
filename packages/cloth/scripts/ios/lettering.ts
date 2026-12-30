/** The rules of the names, `src/lettering.ts`, as Swift constants. */
import { LETTERING } from "../../src/lettering"
import { WRITTEN } from "./metal"

/** The app's font takes its weight as a whole number; the rest are lengths. */
const typeOf = (name: string) => (name === "weight" ? "Int" : "Double")

export const letteringSwift = (): string => `${WRITTEN}
/// How a band's names are written, in points: \`packages/cloth/src/lettering.ts\`, which says what each one is.
enum ClothLettering {
${Object.entries(LETTERING).map(([name, value]) => `    static let ${name}: ${typeOf(name)} = ${value}`).join("\n")}
}
`
