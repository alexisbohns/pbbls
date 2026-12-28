/* node test.js — every sign the latest migration of the domains' signs stores
   equals its source (reference/domain-signs.json), at width 6, and so do the
   signs the stones are tested with. No dependencies, no database. */
"use strict";
const assert = require("assert/strict"), path = require("path"), fs = require("fs");
const root = path.join(__dirname, "..", "..", "..");
const { extents } = require("./extents.js");
const source = require(path.join(root, "reference", "domain-signs.json")).signs;
const sql = fs.readFileSync(path.join(root, "supabase", "migrations", "20270101090000_second_domain_signs.sql"), "utf8");

const stored = [...sql.matchAll(/\('([a-z]+)', \$json\$(.*?)\$json\$::jsonb\)/g)];
assert.deepEqual(stored.map(m => m[1]).sort(), Object.keys(source).sort(), "the migration and the source name the same domains");
assert.equal(stored.length, 18);
const golden = require(path.join(root, "..", "stones", "golden", "signs.json"));
assert.deepEqual(golden, source, "packages/stones/golden/signs.json differs from the source");

for (const [, slug, json] of stored) {
  assert.deepEqual(JSON.parse(json), source[slug].map(d => ({ d, width: 6 })), `${slug}: stored strokes differ from the source`);
}
// Sampled curves plus half the 6-wide stroke stay inside the 200 box.
for (const [slug, paths] of Object.entries(source)) {
  const b = extents(paths);
  assert.ok(Math.min(b.x0, b.y0) - 3 >= 0 && Math.max(b.x1, b.y1) + 3 <= 200, `${slug}: leaves the 200 box ${JSON.stringify(b)}`);
}

console.log(`domain signs: ${stored.length} equal their source`);
