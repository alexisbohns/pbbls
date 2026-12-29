/**
 * The cloth's shaders in Metal, for the iPhone: the web's GLSL, translated by
 * the stones' translator against the cloth's table, and the two small passes
 * written by hand. The app has one Metal library: nothing here may take a name
 * the stones' shaders use.
 */
import { header, translator, type Kit } from "@pbbls/stones/tools/translate"
import { PROGRAMS } from "../../src/glsl/programs"
import { TEXTURES, UNIFORMS } from "./uniform-table"

export const WRITTEN = "// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.\n"

export const KIT: Kit = { uniforms: UNIFORMS, textures: TEXTURES, prefix: "Cloth" }

/** `cloth_reduce` is the web canvas's reduction of a column drawn twice as fine: one bilinear tap, the mean of four. */
const PASSES = `${WRITTEN}#include "ClothShared.h"

// Every pass of the cloth keeps row 0 at the top, so all are turned over alike.
vertex ClothVertex cloth_vertex(uint i [[vertex_id]], constant ClothUniforms& U_ [[buffer(0)]]) {
  float2 a = float2(i == 1 ? 3.0 : -1.0, i == 2 ? 3.0 : -1.0);
  ClothVertex o;
  o.position = float4(a.x, -a.y, 0, 1);
  o.p = a * U_.uExt + U_.uCen;
  return o;
}

// \`from\` is where the drawn column begins, counted from the target's own edge. The working texture may be larger than what was drawn in it.
fragment float4 cloth_reduce(ClothVertex v [[stage_in]], constant float2& from [[buffer(0)]], texture2d<float> column [[texture(0)]]) {
  return column.sample(clothLinear, (2.0 * v.position.xy - from) / float2(column.get_width(), column.get_height()), level(0));
}
`

/** The files of the iPhone's shaders, by name. */
export function metalFiles(): ReadonlyMap<string, string> {
  const translate = translator(KIT)
  const file = (...names: Array<keyof typeof PROGRAMS>) => {
    const passes = names.map((name) => translate(PROGRAMS[name].source, name, { targets: PROGRAMS[name].targets, topDown: true }))
    return `${WRITTEN}#include "ClothShared.h"\n${passes.join("\n")}`
  }
  return new Map([
    ["ClothShared.h", header(KIT, WRITTEN)],
    ["ClothVertex.metal", PASSES],
    ["cotton.metal", file("cotton_weave", "cotton_light")],
    ["patch.metal", file("patch_weave", "patch_light")],
    ["sand.metal", file("cloth_sand")],
  ])
}
