// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
#include "ClothShared.h"

// Every pass of the cloth keeps row 0 at the top, so all are turned over alike.
vertex ClothVertex cloth_vertex(uint i [[vertex_id]], constant ClothUniforms& U_ [[buffer(0)]]) {
  float2 a = float2(i == 1 ? 3.0 : -1.0, i == 2 ? 3.0 : -1.0);
  ClothVertex o;
  o.position = float4(a.x, -a.y, 0, 1);
  o.p = a * U_.uExt + U_.uCen;
  return o;
}

// `from` is where the drawn column begins, counted from the target's own edge. The working texture may be larger than what was drawn in it.
fragment float4 cloth_reduce(ClothVertex v [[stage_in]], constant float2& from [[buffer(0)]], texture2d<float> column [[texture(0)]]) {
  return column.sample(clothLinear, (2.0 * v.position.xy - from) / float2(column.get_width(), column.get_height()), level(0));
}
