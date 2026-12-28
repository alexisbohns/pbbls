/** The Metal written by hand: what every translated pass leans on, and the three small passes. */
import { UNIFORMS } from "./uniform-table"

export const WRITTEN = "// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.\n"

const member = ({ name, type, count }: (typeof UNIFORMS)[number]) => `  ${type} ${name}${count > 1 ? `[${count}]` : ""};`

/** `gatan` and `gmod` keep GLSL's meaning; `fmod` rounds the other way below zero. */
export const HEADER = `${WRITTEN}#pragma once
#include <metal_stdlib>
using namespace metal;
struct StoneUniforms {
${UNIFORMS.map(member).join("\n")}
};
constexpr sampler stoneLinear(coord::normalized, filter::linear, address::clamp_to_edge);
constexpr sampler stoneNearest(coord::normalized, filter::nearest, address::clamp_to_edge);
struct StoneVertex { float4 position [[position]]; float2 p; };
struct StoneTwo { float4 a [[color(0)]]; float4 b [[color(1)]]; };
inline float gatan(float a) { return atan(a); }
inline float gatan(float y, float x) { return atan2(y, x); }
inline float gmod(float a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float b) { return a - b * floor(a / b); }
inline float3 gmod(float3 a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float2 b) { return a - b * floor(a / b); }
inline float2x2 operator-(float2x2 m) { return m * -1.0f; }
`

/**
 * \`stone_glyph\` is the web's GLYPH_FRAGMENT with the drawing in a buffer.
 * \`stone_reduce\` is the web canvas's reduction of a picture: one bilinear tap.
 */
export const PASSES = `${WRITTEN}#include "StoneShared.h"

// \`flip\` (vertex buffer 1) is -1 for the passes that keep row 0 at the lowest y,
// as WebGL does: sign, matter, the four probes and geometry. It is +1 for those
// that draw a picture, whose row 0 is at the top: light and reduce.
vertex StoneVertex stone_vertex(uint i [[vertex_id]], constant StoneUniforms& U_ [[buffer(0)]], constant float& flip [[buffer(1)]]) {
  float2 a = float2(i == 1 ? 3.0 : -1.0, i == 2 ? 3.0 : -1.0);
  StoneVertex o;
  o.position = float4(a.x, a.y * flip, 0, 1);
  o.p = a * U_.uExt + U_.uCen;
  return o;
}

// A segment of the drawing: its two ends, how far along the drawing each is, and how wide the tool cuts
// there. A first width below 0 is a stroke's square entry.
struct GlyphSegment { float4 ends; float2 along; float2 width; };

fragment float2 stone_glyph(StoneVertex v [[stage_in]], constant int& n [[buffer(0)]], const device GlyphSegment* segments [[buffer(1)]]) {
  float m = 1e9, t = 0;
  for (int i = 0; i < n; i++) {
    float4 s = segments[i].ends;
    float2 q = segments[i].along, z = segments[i].width, d = s.zw - s.xy, w = v.p - s.xy;
    float k = clamp(dot(w, d) / (dot(d, d) + 1e-9), 0., 1.), l = length(w - k * d);
    if (z.x < 0.) {
      float side = max(length(d), 1e-6), b = -dot(w, d) / side;
      if (b > 0.) l = max(length(w + b * d / side), b * 2.2);
    }
    l /= mix(abs(z.x), z.y, k);
    if (l < m) { m = l; t = mix(q.x, q.y, k); }
  }
  return float2(m, t);
}

// \`size\` is the target's, in pixels.
fragment float4 stone_reduce(StoneVertex v [[stage_in]], constant float2& size [[buffer(0)]], texture2d<float> picture [[texture(0)]]) {
  return picture.sample(stoneLinear, v.position.xy / size, level(0));
}
`
