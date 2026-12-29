/**
 * The stones' shaders in Metal, for the iPhone: the web's GLSL, translated by
 * `translate.ts` against the stones' table.
 */
import { CONCEPTS } from "../../src/concepts"
import { GEOMETRY_FRAGMENT } from "../../src/glsl/bake"
import { shaderSources } from "../../src/shader-source"
import { HEADER, KIT, PASSES, WRITTEN } from "./metal-runtime"
import { translator } from "./translate"

const translate = translator(KIT)

/** One GLSL fragment shader as the Metal function `<material>_<pass>`. Only `bake` writes two targets, only `light` draws a picture. */
export function toMetal(source: string, material: string, pass: string): string {
  return translate(source, `${material}.${pass}`, { targets: pass === "bake" ? 2 : 1, topDown: pass === "light" })
}

const file = (...passes: string[]) => `${WRITTEN}#include "StoneShared.h"\n${passes.join("\n")}`

/** The files of the iPhone's shaders, by name. */
export function metalFiles(): ReadonlyMap<string, string> {
  const materials = Object.values(CONCEPTS).map((concept) => {
    const { bake, light } = shaderSources(concept)
    return [`${concept.id}.metal`, file(toMetal(bake, concept.id, "bake"), toMetal(light, concept.id, "light"))] as const
  })
  return new Map([
    ["StoneShared.h", HEADER],
    ["StoneVertex.metal", PASSES],
    ["geometry.metal", file(toMetal(GEOMETRY_FRAGMENT, "geometry", "shared"))],
    ...materials,
  ])
}
