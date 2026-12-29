/**
 * Writes uniforms as the bytes of a Metal struct, so that the phone copies them
 * as they are. Members and order come from the table the header is written from;
 * the offsets follow Metal's alignment rules. The exports other than `packer`
 * are the stones' struct, `StoneUniforms`.
 */
import { UNIFORMS, type Uniform, type UniformType } from "./uniform-table"

const COMPONENTS: Record<UniformType, number> = { float: 1, int: 1, float2: 2, float3: 3, float4: 4 }

/** A float3 takes and aligns to the room of a float4, alone or in an array. */
const strideOf = (type: UniformType) => (type === "float3" ? 4 : COMPONENTS[type]) * 4

interface Member extends Uniform {
  offset: number
}

const roundUp = (bytes: number, step: number) => Math.ceil(bytes / step) * step

/** The layout of the struct that holds `uniforms`, in their order. */
export function packer(uniforms: readonly Uniform[]) {
  const members = new Map<string, Member>()
  let end = 0
  for (const uniform of uniforms) {
    const offset = roundUp(end, strideOf(uniform.type))
    members.set(uniform.name, { ...uniform, offset })
    end = offset + strideOf(uniform.type) * uniform.count
  }

  /** The struct is as aligned as its widest member. */
  const bytes = roundUp(end, Math.max(...uniforms.map(({ type }) => strideOf(type))))

  function member(name: string): Member {
    const found = members.get(name)
    if (!found) throw new Error(`uniforms: no uniform ${name}`)
    return found
  }

  const offsetOf = (name: string): number => member(name).offset

  /** Numbers by uniform, arrays flat. What is left out, or past the end of a shorter list, is zero. */
  function pack(values: Readonly<Record<string, number | readonly number[]>>): ArrayBuffer {
    const buffer = new ArrayBuffer(bytes)
    const view = new DataView(buffer)
    for (const [name, value] of Object.entries(values)) {
      const { type, count, offset } = member(name)
      const list = typeof value === "number" ? [value] : value
      const size = COMPONENTS[type]
      if (list.length > size * count) throw new Error(`uniforms: ${list.length} numbers for ${name}, room for ${size * count}`)
      list.forEach((x, i) => {
        const at = offset + Math.floor(i / size) * strideOf(type) + (i % size) * 4
        // Every iPhone is little endian.
        if (type === "int") view.setInt32(at, x, true)
        else view.setFloat32(at, x, true)
      })
    }
    return buffer
  }

  return { bytes, offsetOf, pack }
}

const stones = packer(UNIFORMS)
export const STRUCT_BYTES = stones.bytes
export const offsetOf = stones.offsetOf
export const pack = stones.pack
