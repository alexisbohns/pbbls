// Written by `npm run generate --workspace=@pbbls/cloth`. Never edit it.
#pragma once
#include <metal_stdlib>
using namespace metal;
struct ClothUniforms {
  float2 uExt;
  float2 uCen;
  float2 uOrigin;
  float2 uDrawn;
  float2 uCentre;
  float2 uTongue;
  float4 uCloth;
  float4 uNames;
  float4 uTurns;
  float4 uMarks[8];
  float4 uPens[8];
  float3 uDark;
  float3 uLight;
  float3 uYarn;
  float3 uHem;
  float3 uBase;
  float3 uEdge;
  float3 uRound;
  float3 uPaper;
  float3 uScallop[4];
  float uPerPoint;
  float uNight;
  float uReach;
  float uEnds;
  float uRadius;
  float uInk;
  int uMarkN;
  int uStitching;
  int uGround;
  int uScallopN;
  int uStoneN;
};
constexpr sampler clothLinear(coord::normalized, filter::linear, address::clamp_to_edge);
constexpr sampler clothNearest(coord::normalized, filter::nearest, address::clamp_to_edge);
struct ClothVertex { float4 position [[position]]; float2 p; };
struct ClothTwo { float4 a [[color(0)]]; float4 b [[color(1)]]; };
inline float gatan(float a) { return atan(a); }
inline float gatan(float y, float x) { return atan2(y, x); }
inline float gmod(float a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float b) { return a - b * floor(a / b); }
inline float3 gmod(float3 a, float b) { return a - b * floor(a / b); }
inline float2 gmod(float2 a, float2 b) { return a - b * floor(a / b); }
inline float2x2 operator-(float2x2 m) { return m * -1.0f; }
