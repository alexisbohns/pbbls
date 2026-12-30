// Written by `npm run generate --workspace=@pbbls/stones`. Never edit it.
#pragma once
#include <metal_stdlib>
using namespace metal;
struct StoneUniforms {
  float2 uExt;
  float2 uCen;
  float2 uHalf;
  float2 uTilt;
  float4 uBake;
  float4 uGbox;
  float3 uWeight;
  float uTexel;
  float uSeed;
  float uPx;
  float uAA;
  float uGw;
  float uGs;
  float uGlyph;
  float uBlank;
  float uNight;
  float uT;
  float uK;
  float uCut;
  float uSoft;
  float uProbe;
  int uFrom;
  int uSize;
  int uPol;
  int uEmo;
  int uPlaneN;
  int uDataN;
  float3 uPal[15];
  float3 uFam[35];
  float4 uPlanes[48];
  float4 uData[32];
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
