// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#include "StoneShared.h"

vertex StoneVertex stone_vertex(uint i [[vertex_id]], constant StoneUniforms& U_ [[buffer(0)]], constant float& flip [[buffer(1)]]) {
  float2 a = float2(i == 1 ? 3.0 : -1.0, i == 2 ? 3.0 : -1.0);
  StoneVertex o;
  o.position = float4(a.x, a.y * flip, 0, 1);
  o.p = a * U_.uExt + U_.uCen;
  return o;
}

// A segment of the drawing: its two ends, and how far along the drawing each is.
struct GlyphSegment { float4 ends; float2 along; };

fragment float2 stone_glyph(StoneVertex v [[stage_in]], constant int& n [[buffer(0)]], const device GlyphSegment* segments [[buffer(1)]]) {
  float m = 1e9, t = 0;
  for (int i = 0; i < n; i++) {
    float4 s = segments[i].ends;
    float2 q = segments[i].along, d = s.zw - s.xy, w = v.p - s.xy;
    float k = clamp(dot(w, d) / (dot(d, d) + 1e-9), 0., 1.), l = length(w - k * d);
    if (l < m) { m = l; t = mix(q.x, q.y, k); }
  }
  return float2(m, t);
}

// `size` is the target's, in pixels.
fragment float4 stone_reduce(StoneVertex v [[stage_in]], constant float2& size [[buffer(0)]], texture2d<float> picture [[texture(0)]]) {
  return picture.sample(stoneLinear, v.position.xy / size, level(0));
}
