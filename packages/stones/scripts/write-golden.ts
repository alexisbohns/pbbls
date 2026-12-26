/**
 * Writes `golden/stones.json`. Run it only when the stones were meant to move,
 * and say so in the commit: the ports must then follow.
 *
 *   npm run golden --workspace=@pbbls/stones
 */
import { writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"
import "./load-fields"
import { goldenSet } from "./golden-set"

const { signs, stones, ...rest } = goldenSet()
const lines = (rows: readonly string[]) => rows.join(",\n")
const text = `{
${lines(Object.entries(rest).map(([name, value]) => `"${name}":${JSON.stringify(value)}`))},
"signs":{
${lines(Object.entries(signs).map(([name, value]) => `"${name}":${JSON.stringify(value)}`))}
},
"stones":[
${lines(stones.map((stone) => JSON.stringify(stone)))}
]
}
`
writeFileSync(fileURLToPath(new URL("../golden/stones.json", import.meta.url)), text)
console.log(`${stones.length} stones, ${text.length} bytes`)
