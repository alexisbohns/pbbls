/**
 * The one list of what the cloth's shaders receive, in the shape of the stones'.
 * The Metal header is written from it and the uniforms are packed from it, so
 * the order is the memory layout: change it only with a `generate`.
 */
import type { Uniform, UniformType } from "@pbbls/stones/tools/uniform-table"
import { MAX_MARKS, MAX_SCALLOP } from "../../src/limits"

const uniform = (name: string, type: UniformType, count = 1): Uniform => ({ name, type, count })
const each = (type: UniformType, ...names: string[]) => names.map((name) => uniform(name, type))

export const UNIFORMS: ReadonlyArray<Uniform> = [
  ...each("float2", "uExt", "uCen", "uOrigin", "uDrawn", "uCentre", "uTongue"),
  ...each("float4", "uCloth", "uNames", "uTurns"),
  uniform("uMarks", "float4", MAX_MARKS),
  uniform("uPens", "float4", MAX_MARKS),
  ...each("float3", "uDark", "uLight", "uYarn", "uHem", "uBase", "uEdge", "uRound", "uPaper"),
  uniform("uScallop", "float3", MAX_SCALLOP),
  ...each("float", "uPerPoint", "uNight", "uReach", "uEnds", "uRadius", "uInk"),
  ...each("int", "uMarkN", "uStitching", "uGround", "uScallopN", "uStoneN"),
]

/** The textures of the passes: a texture's place here is its Metal index. */
export const TEXTURES: ReadonlyArray<string> = ["tThread", "tOutline", "tNames", "tRelief", "tDye"]
