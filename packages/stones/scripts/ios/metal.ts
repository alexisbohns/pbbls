/**
 * Translates the stone shaders from GLSL ES 3.00 to Metal, for the iPhone.
 *
 * It is no compiler: it knows the GLSL these shaders are written in, and no
 * more. A new construct shows up as a Metal compile error. A new uniform or
 * texture throws here, because the app would otherwise pack the wrong bytes.
 */
import { CONCEPTS } from "../../src/concepts"
import { GEOMETRY_FRAGMENT } from "../../src/glsl/bake"
import { shaderSources } from "../../src/shader-source"
import { HEADER, PASSES, WRITTEN } from "./metal-runtime"
import { TEXTURES, UNIFORMS, type UniformType } from "./uniform-table"

const GLSL_TYPES: Record<string, UniformType> = { float: "float", int: "int", vec2: "float2", vec3: "float3", vec4: "float4" }

const BY_NAME = new Map(UNIFORMS.map((u) => [u.name, u]))

interface Source {
  code: string
  /** `#define` lines, lifted out because the code goes inside a struct. */
  defines: string[]
}

/** The index of the parenthesis that closes the one at `open`. */
function closing(code: string, open: number): number {
  let depth = 0
  for (let i = open; i < code.length; i++) {
    if (code[i] === "(") depth++
    else if (code[i] === ")" && --depth === 0) return i
  }
  throw new Error(`stones: unclosed parenthesis near "${code.slice(open, open + 60)}"`)
}

/** Turns the parentheses opened at `open` into braces. */
function braced(code: string, open: number): string {
  const end = closing(code, open)
  return `${code.slice(0, open)}{${code.slice(open + 1, end)}}${code.slice(end + 1)}`
}

/** Settles the `#ifdef`s as the GLSL compiler would, and drops what only GLSL reads. */
function preprocess(source: string): Source {
  let code = source.replace(/\/\/[^\n]*/g, "")
  const on = new Set([...code.matchAll(/^#define (BAKE|CER)\b.*$/gm)].map((found) => found[1]))
  code = code
    .replace(/^#define (BAKE|CER)\b.*$/gm, "")
    .replace(/^#version.*$/m, "")
    .replace(/^precision.*$/gm, "")
    .replace(/#ifdef (\w+)\n([\s\S]*?)(?:#else\n([\s\S]*?))?#endif/g, (_, flag: string, yes: string, no?: string) => (on.has(flag) ? yes : (no ?? "")))
    // The vertex's output and the two targets: the Metal struct holds them.
    .replace(/^in vec2 vP;.*$/m, "")
  // Only the plain `#ifdef` blocks above are settled. Any other would reach Metal undecided.
  const left = /^[ \t]*#[ \t]*(if|ifdef|ifndef|elif|else|endif)\b.*$/m.exec(code)
  if (left) throw new Error(`stones: a preprocessor conditional is not settled: ${left[0].trim()}`)
  const defines: string[] = []
  code = code.replace(/^\s*#define[^\n]*$/gm, (line) => {
    defines.push(line.trim())
    return ""
  })
  return { code, defines }
}

/** Throws unless the table holds this declaration, with the same type and size. */
function checkDeclared(label: string, type: string, declaration: string): void {
  const [, name, count] = /^(\w+)(?:\[(\d+)\])?$/.exec(declaration.trim()) ?? []
  if (type === "sampler2D") {
    if (TEXTURES.includes(name)) return
    throw new Error(`stones: ${label} reads a texture the table does not know: ${declaration}`)
  }
  const known = BY_NAME.get(name)
  if (!known) throw new Error(`stones: ${label} reads a uniform the table does not know: ${declaration}`)
  if (known.type !== GLSL_TYPES[type] || known.count !== Number(count ?? 1)) {
    throw new Error(`stones: ${label} declares ${type} ${declaration}, unlike the table`)
  }
}

/** Removes the uniform declarations: Metal receives them in one struct. */
function dropUniforms(code: string, label: string): string {
  return code.replace(/uniform\s+(\w+)\s+([^;]+);/g, (_, type: string, list: string) => {
    for (const declaration of list.split(",")) checkDeclared(label, type, declaration)
    return ""
  })
}

/** `out` and `inout` parameters are references in Metal. */
function references(code: string): string {
  return code
    .replace(/\binout\s+(\w+)\s+/g, "thread $1& ")
    .replace(/\bout\s+(\w+)\s+/g, "thread $1& ")
    .replace(/([(,]\s*)in\s+(\w+\s)/g, "$1$2")
}

/** `Name(a, b)` builds a GLSL struct, `Name{a, b}` a Metal one. */
function structConstructors(code: string): string {
  for (const [, name] of [...code.matchAll(/struct\s+(\w+)\s*\{/g)]) {
    const call = new RegExp(`\\b${name}\\(`)
    for (let at = code.search(call); at >= 0; at = code.search(call)) code = braced(code, code.indexOf("(", at))
  }
  return code
}

/** The words that differ. `shape` says how the pass samples the silhouette. */
function words(code: string, shape: "SAMPLE" | "NEAREST"): string {
  return code
    .replace(/\bvec([234])\b/g, "float$1")
    .replace(/\bivec([234])\b/g, "int$1")
    .replace(/\buvec([234])\b/g, "uint$1")
    .replace(/\bmat([23])\b/g, "float$1x$1")
    .replace(/\batan\(/g, "gatan(")
    .replace(/\bmod\(/g, "gmod(")
    .replace(/\btexelFetch\(/g, "FETCH(")
    .replace(/\btexture\(tShape,/g, `${shape}(tShape,`)
    .replace(/\btexture\(/g, "SAMPLE(")
    .replace(/\bu[A-Z]\w*\b/g, (name) => (BY_NAME.has(name) ? `U_.${name}` : name))
    .replace(/\bvP\b/g, "vP_")
    // Read only by the passes drawn with row 0 at the lowest y, where the two agree.
    .replace(/\bgl_FragCoord\b/g, "v_.position")
}

/** An array constant cannot be a member of the struct: it goes before it, at file scope. */
function liftTables(code: string): { code: string; tables: string[] } {
  const declaration = /\bconst\s+(float[234]?|int)\s+(\w+)\[(\d+)\]\s*=\s*\1\[\3\]\(/
  const tables: string[] = []
  for (let found = declaration.exec(code); found; found = declaration.exec(code)) {
    const [text, type, name, count] = found
    const open = found.index + text.length - 1
    const end = closing(code, open)
    tables.push(`constant ${type} ${name}[${count}]={${code.slice(open + 1, end)}};`)
    code = code.slice(0, found.index) + code.slice(end + 1).replace(/^\s*;/, "")
  }
  return { code, tables }
}

const READERS = [
  "#define SAMPLE(t,u) t.sample(stoneLinear,(u),level(0))",
  "#define NEAREST(t,u) t.sample(stoneNearest,(u),level(0))",
  "#define FETCH(t,u,l) t.read(uint2(u))",
]

/**
 * One pass as a fragment function. The GLSL globals and functions become the
 * members of a struct, so they still see the uniforms and textures by name.
 */
function fragment(id: string, two: boolean, { code, defines }: Source, tables: string[]): string {
  const used = TEXTURES.filter((name) => new RegExp(`\\b${name}\\b`).test(code + defines.join()))
  const members = used.map((name) => `texture2d<float> ${name};`).join(" ")
  const arguments_ = used.map((name) => `, texture2d<float> ${name} [[texture(${TEXTURES.indexOf(name)})]]`).join("")
  const undefine = defines.map((line) => `#undef ${/#define (\w+)/.exec(line)?.[1]}`)
  return `${defines.join("\n")}
namespace ${id}_ns { ${tables.join("\n")}
struct Pass {
constant StoneUniforms& U_; ${members} float2 vP_; StoneVertex v_; float4 o0, o1;
${code}
}; }
fragment ${two ? "StoneTwo" : "float4"} ${id}(StoneVertex v [[stage_in]], constant StoneUniforms& U_ [[buffer(0)]]${arguments_}) {
  ${id}_ns::Pass s{U_, ${used.map((name) => `${name}, `).join("")}v.p, v, float4(0), float4(0)}; s.main_(); return ${two ? "{s.o0, s.o1}" : "s.o0"}; }
${undefine.join("\n")}
`
}

/** One GLSL fragment shader as the Metal function `<material>_<pass>`. Only `bake` writes two targets. */
export function toMetal(source: string, material: string, pass: string): string {
  const glsl = preprocess(source)
  // A picture is drawn with row 0 at the top: there, Metal's position is not gl_FragCoord.
  if (pass === "light" && /\bgl_FragCoord\b/.test(glsl.code + glsl.defines.join())) throw new Error(`stones: ${material}.light reads gl_FragCoord`)
  const shape = pass === "light" ? "SAMPLE" : "NEAREST"
  let code = references(dropUniforms(glsl.code, `${material}.${pass}`))
  // The engine's one vector comparison; the Metal compiler catches any new one.
  code = structConstructors(code).replace(/\bif\(q!=e\)/g, "if(any(q!=e))")
  const lifted = liftTables(words(code, shape).replace(/void main\(\)/, "void main_()"))
  const defines = [...glsl.defines.map((line) => words(line, shape)), ...READERS]
  const id = `${material.replaceAll("-", "_")}_${pass}`
  return fragment(id, pass === "bake", { code: lifted.code.replace(/\n\s*\n+/g, "\n"), defines }, lifted.tables)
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
