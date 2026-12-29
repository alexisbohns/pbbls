/**
 * Translates shaders from GLSL ES 3.00 to Metal, for the iPhone, against a table
 * of what they receive.
 *
 * It is no compiler: it knows the GLSL our shaders are written in, and no more.
 * A new construct shows up as a Metal compile error. A new uniform or texture
 * throws here, because the app would otherwise pack the wrong bytes.
 */
import type { Uniform, UniformType } from "./uniform-table"

export interface Kit {
  uniforms: readonly Uniform[]
  /** The textures of the passes: a texture's place here is its Metal index. */
  textures: readonly string[]
  /** Starts the Metal names: "Stone" gives `StoneUniforms` and `stoneLinear`. */
  prefix: string
}

export interface Target {
  /** Colour targets the pass writes. */
  targets: 1 | 2
  /** The pass draws a picture, whose row 0 is at the top. */
  topDown: boolean
}

const member = ({ name, type, count }: Uniform) => `  ${type} ${name}${count > 1 ? `[${count}]` : ""};`

/** Names the engine in errors: "stones". */
const whose = ({ prefix }: Kit) => `${prefix.toLowerCase()}s`

/**
 * What every translated pass leans on. `written` is the generator's mark, the first line of the file.
 * `gatan` and `gmod` keep GLSL's meaning; `fmod` rounds the other way below zero.
 */
export function header(kit: Kit, written: string): string {
  const { prefix, uniforms } = kit
  const lower = prefix.toLowerCase()
  return `${written}#pragma once
#include <metal_stdlib>
using namespace metal;
struct ${prefix}Uniforms {
${uniforms.map(member).join("\n")}
};
constexpr sampler ${lower}Linear(coord::normalized, filter::linear, address::clamp_to_edge);
constexpr sampler ${lower}Nearest(coord::normalized, filter::nearest, address::clamp_to_edge);
struct ${prefix}Vertex { float4 position [[position]]; float2 p; };
struct ${prefix}Two { float4 a [[color(0)]]; float4 b [[color(1)]]; };
inline float gatan(float a) { return atan(a); }
inline float gatan(float y, float x) { return atan2(y, x); }
inline float gmod(float a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float b) { return a - b * floor(a / b); }
inline float3 gmod(float3 a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float2 b) { return a - b * floor(a / b); }
inline float2x2 operator-(float2x2 m) { return m * -1.0f; }
`
}

const GLSL_TYPES: Record<string, UniformType> = { float: "float", int: "int", vec2: "float2", vec3: "float3", vec4: "float4" }

interface Source {
  code: string
  /** `#define` lines, lifted out because the code goes inside a struct. */
  defines: string[]
}

/** The index of the parenthesis that closes the one at `open`. */
function closing(code: string, open: number, who: string): number {
  let depth = 0
  for (let i = open; i < code.length; i++) {
    if (code[i] === "(") depth++
    else if (code[i] === ")" && --depth === 0) return i
  }
  throw new Error(`${who}: unclosed parenthesis near "${code.slice(open, open + 60)}"`)
}

/** Turns the parentheses opened at `open` into braces. */
function braced(code: string, open: number, who: string): string {
  const end = closing(code, open, who)
  return `${code.slice(0, open)}{${code.slice(open + 1, end)}}${code.slice(end + 1)}`
}

/** Settles the `#ifdef`s as the GLSL compiler would, and drops what only GLSL reads. */
function preprocess(source: string, who: string): Source {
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
  if (left) throw new Error(`${who}: a preprocessor conditional is not settled: ${left[0].trim()}`)
  const defines: string[] = []
  code = code.replace(/^\s*#define[^\n]*$/gm, (line) => {
    defines.push(line.trim())
    return ""
  })
  return { code, defines }
}

/** Throws unless the table holds this declaration, with the same type and size. */
function checkDeclared(kit: Kit, label: string, type: string, declaration: string): void {
  const [, name, count] = /^(\w+)(?:\[(\d+)\])?$/.exec(declaration.trim()) ?? []
  if (type === "sampler2D") {
    if (kit.textures.includes(name)) return
    throw new Error(`${whose(kit)}: ${label} reads a texture the table does not know: ${declaration}`)
  }
  const known = kit.uniforms.find((uniform) => uniform.name === name)
  if (!known) throw new Error(`${whose(kit)}: ${label} reads a uniform the table does not know: ${declaration}`)
  if (known.type !== GLSL_TYPES[type] || known.count !== Number(count ?? 1)) {
    throw new Error(`${whose(kit)}: ${label} declares ${type} ${declaration}, unlike the table`)
  }
}

/** Removes the uniform declarations: Metal receives them in one struct. */
function dropUniforms(code: string, kit: Kit, label: string): string {
  return code.replace(/uniform\s+(\w+)\s+([^;]+);/g, (_, type: string, list: string) => {
    for (const declaration of list.split(",")) checkDeclared(kit, label, type, declaration)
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
function structConstructors(code: string, who: string): string {
  for (const [, name] of [...code.matchAll(/struct\s+(\w+)\s*\{/g)]) {
    const call = new RegExp(`\\b${name}\\(`)
    for (let at = code.search(call); at >= 0; at = code.search(call)) code = braced(code, code.indexOf("(", at), who)
  }
  return code
}

/** The words that differ. `shape` says how the pass samples the stones' silhouette, `tShape`. */
function words(code: string, uniforms: ReadonlySet<string>, shape: "SAMPLE" | "NEAREST"): string {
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
    .replace(/\bu[A-Z]\w*\b/g, (name) => (uniforms.has(name) ? `U_.${name}` : name))
    .replace(/\bvP\b/g, "vP_")
    // Read only by the passes drawn with row 0 at the lowest y, where the two agree.
    .replace(/\bgl_FragCoord\b/g, "v_.position")
}

/** An array constant cannot be a member of the struct: it goes before it, at file scope. */
function liftTables(code: string, who: string): { code: string; tables: string[] } {
  const declaration = /\bconst\s+(float[234]?|int)\s+(\w+)\[(\d+)\]\s*=\s*\1\[\3\]\(/
  const tables: string[] = []
  for (let found = declaration.exec(code); found; found = declaration.exec(code)) {
    const [text, type, name, count] = found
    const open = found.index + text.length - 1
    const end = closing(code, open, who)
    tables.push(`constant ${type} ${name}[${count}]={${code.slice(open + 1, end)}};`)
    code = code.slice(0, found.index) + code.slice(end + 1).replace(/^\s*;/, "")
  }
  return { code, tables }
}

const readers = (lower: string) => [
  `#define SAMPLE(t,u) t.sample(${lower}Linear,(u),level(0))`,
  `#define NEAREST(t,u) t.sample(${lower}Nearest,(u),level(0))`,
  "#define FETCH(t,u,l) t.read(uint2(u))",
]

/**
 * One pass as a fragment function. The GLSL globals and functions become the
 * members of a struct, so they still see the uniforms and textures by name.
 */
function fragment({ textures, prefix }: Kit, id: string, two: boolean, { code, defines }: Source, tables: string[]): string {
  const used = textures.filter((name) => new RegExp(`\\b${name}\\b`).test(code + defines.join()))
  const members = used.map((name) => `texture2d<float> ${name};`).join(" ")
  const arguments_ = used.map((name) => `, texture2d<float> ${name} [[texture(${textures.indexOf(name)})]]`).join("")
  const undefine = defines.map((line) => `#undef ${/#define (\w+)/.exec(line)?.[1]}`)
  return `${defines.join("\n")}
namespace ${id}_ns { ${tables.join("\n")}
struct Pass {
constant ${prefix}Uniforms& U_; ${members} float2 vP_; ${prefix}Vertex v_; float4 o0, o1;
${code}
}; }
fragment ${two ? `${prefix}Two` : "float4"} ${id}(${prefix}Vertex v [[stage_in]], constant ${prefix}Uniforms& U_ [[buffer(0)]]${arguments_}) {
  ${id}_ns::Pass s{U_, ${used.map((name) => `${name}, `).join("")}v.p, v, float4(0), float4(0)}; s.main_(); return ${two ? "{s.o0, s.o1}" : "s.o0"}; }
${undefine.join("\n")}
`
}

/**
 * Gives the translator of one table: a GLSL fragment shader becomes a Metal
 * function. `id` names the pass, `<thing>.<pass>`; in Metal it is `<thing>_<pass>`.
 */
export function translator(kit: Kit): (source: string, id: string, pass: Target) => string {
  const who = whose(kit)
  const uniforms = new Set(kit.uniforms.map(({ name }) => name))
  return (source, id, { targets, topDown }) => {
    const glsl = preprocess(source, who)
    // A picture is drawn with row 0 at the top: there, Metal's position is not gl_FragCoord.
    if (topDown && /\bgl_FragCoord\b/.test(glsl.code + glsl.defines.join())) throw new Error(`${who}: ${id} reads gl_FragCoord`)
    const shape = topDown ? "SAMPLE" : "NEAREST"
    let code = references(dropUniforms(glsl.code, kit, id))
    // The engines' one vector comparison; the Metal compiler catches any new one.
    code = structConstructors(code, who).replace(/\bif\(q!=e\)/g, "if(any(q!=e))")
    const lifted = liftTables(words(code, uniforms, shape).replace(/void main\(\)/, "void main_()"), who)
    const defines = [...glsl.defines.map((line) => words(line, uniforms, shape)), ...readers(kit.prefix.toLowerCase())]
    return fragment(kit, id.replace(/[^\w]/g, "_"), targets === 2, { code: lifted.code.replace(/\n\s*\n+/g, "\n"), defines }, lifted.tables)
  }
}
