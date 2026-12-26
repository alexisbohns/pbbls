/** Loads the fields from the package itself, for tests and scripts that run in Node. */
import { readFileSync } from "node:fs"
import { gunzipSync } from "node:zlib"
import { decodeFields } from "../src/fields"

const file = gunzipSync(readFileSync(new URL("../fields/fields-v2.bin", import.meta.url)))
decodeFields(new Uint8Array(file).buffer)
