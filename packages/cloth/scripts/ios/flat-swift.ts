/** The rules of the flat cloth, `flat.ts`, as Swift constants: the first frame has neither the script nor Metal. */
import { PATCH_EDGE } from "../../src/glsl/patch"
import { TONGUES } from "../../src/tongue"
import type { Patch, Shape, ThreadSet, Tongue } from "../../src/types"
import { cottonColours, edgeOf, padOf, patchColours, patchDrop, patchRoom, pens, scallopLeft, scallopOf, sewing, type FlatColours } from "./flat"
import { WRITTEN } from "./metal"

const SHAPES: readonly Shape[] = ["round", "pebble", "pentagon", "hexagon", "shield"]
const THREADS: readonly ThreadSet[] = ["garance", "sapin", "nuit", "ocre", "prune", "ecru", "ciel", "rose", "encre"]
const STITCHINGS: ReadonlyArray<readonly [name: string, stitching: Patch["stitching"]]> = [["cut", 1], ["border", 2], ["line", 3], ["ground", 4]]
const ENDS: ReadonlyArray<Tongue["end"]> = ["round", "split"]

/** A number the shader alone holds. */
function shaders(what: RegExp): number {
  const found = what.exec(PATCH_EDGE)?.[1]
  if (!found) throw new Error(`cloth: ${what} is no longer in the patch's shader`)
  return Number(found)
}

/** The width of a patch's border, and how far a scalloped patch's ground goes: as shares of the radius and of the plain edge. */
export const patchBorder = (): number => shaders(/uRadius\*\(uStitching==1\?\.?[\d.]+:([\d.]+)\)/)
export const scallopGround = (): number => shaders(/return Rim\(inside,\(b\.w\*([\d.]+)\*uRadius-rho\)/)

const number = (value: number) => String(Number(value.toFixed(4)))
const fields = (values: Record<string, number>) => Object.entries(values).map(([name, value]) => `${name}: ${number(value)}`).join(", ")
const colour = (c: readonly number[]) => `Colour(${fields({ red: c[0], green: c[1], blue: c[2] })})`

function colours(indent: string, { cloth, thread, names }: FlatColours, hem?: number[]): string {
  const own = { cloth, thread, names, hem }
  const lines = Object.entries(own).map(([name, value]) => `${indent}    ${name}: ${value ? colour(value) : "nil"}`)
  return `Colours(\n${lines.join(",\n")})`
}

const bound = (name: string, own: FlatColours) => `    static let ${name} = ${colours("    ", own, own.hem)}`

function list(values: readonly number[]): string {
  const rows: string[] = []
  for (let i = 0; i < values.length; i += 14) rows.push(`        ${values.slice(i, i + 14).map(number).join(", ")}`)
  return `[\n${rows.join(",\n")}\n    ]`
}

/** Every case written out: Swift then refuses a missing one. */
const cases = (all: ReadonlyArray<readonly [name: string, value: string]>) => all.map(([name, value]) => `        case .${name}: ${value}`).join("\n")

export function flatSwift(): string {
  const { small, dot } = sewing()
  const { cotton, stitches, patch } = pens()
  const pad = {
    cotton: padOf({ kind: "tongue", end: "round" }),
    patch: padOf({ kind: "patch", radius: 30, shape: "round", threads: "ecru", ground: "plain", stitching: 1, scallop: null, strokes: null }),
    sand: padOf({ kind: "sand", side: 1, pebbles: [] }),
  }
  return `${WRITTEN}
/// What the flat cloth is drawn from, in points: \`packages/cloth/scripts/ios/flat.ts\`, which asks the engine.
enum ClothFlatRules {
    /// From 0 to 1.
    struct Colour: Hashable { let red: Double, green: Double, blue: Double }
    /// \`names\` are the cotton's only. \`hem\` is a patch's border: that of the cotton is too thin to be drawn flat.
    struct Colours: Hashable { let cloth: Colour, thread: Colour, names: Colour?, hem: Colour? }
    /// The tongue hangs from above; \`cut\` is how deep its foot is split.
    struct Tongue { let width: Double, height: Double, cut: Double }

    /// The room around the cloth, where its shadow falls.
    static let cottonPad: Double = ${number(pad.cotton)}
    static let patchPad: Double = ${number(pad.patch)}
    static let sandPad: Double = ${number(pad.sand)}

    /// A drawing whose longest side is under this, as it was drawn, does not fill its room.
    static let smallDrawing: Double = ${number(small)}
    /// Radius of a dot, as a share of the drawing's longest side.
    static let dot: Double = ${number(dot)}

    /// Half the width of the thread of a mark \`side\` points across.
    static func cottonPen(side: Double) -> Double { min(${number(cotton.most)}, max(${number(cotton.least)}, ${number(cotton.share)} * side)) }
    /// The share of that width each stitch takes.
    static func stitchWidth(_ stitch: ClothBand.Stitch) -> Double {
        switch stitch {
${cases(Object.entries(stitches).map(([name, width]) => [name, number(width)]))}
        }
    }
    static func patchPen(radius: Double) -> Double { max(${number(patch.least)}, ${number(patch.share)} * radius) }

    /// The width of a patch's border, as a share of its radius.
    static let border: Double = ${number(patchBorder())}
    /// How far a scalloped patch's ground goes, as a share of its plain edge.
    static let scallopGround: Double = ${number(scallopGround())}

    /// What the light leaves of a scallop's colours, which come with the piece.
    static func scallopLight(night: Bool) -> Double { night ? ${number(scallopLeft(true))} : ${number(scallopLeft(false))} }

    static func cotton(night: Bool) -> Colours { night ? cottonNight : cottonDay }
    static let cottonDay = ${colours("    ", cottonColours(false))}
    static let cottonNight = ${colours("    ", cottonColours(true))}

    static func patch(_ threads: ClothPatch.Threads, night: Bool) -> Colours {
        switch threads {
${cases(THREADS.map((set) => [set, `night ? ${set}Night : ${set}Day`]))}
        }
    }
${THREADS.flatMap((set) => [bound(`${set}Day`, patchColours(set, false)), bound(`${set}Night`, patchColours(set, true))]).join("\n")}

    static func tongue(_ end: ClothTongue.End) -> Tongue {
        switch end {
${cases(ENDS.map((end) => [end, `Tongue(${fields({ width: TONGUES[end].width, height: TONGUES[end].height, cut: TONGUES[end].cut })})`]))}
        }
    }

    /// The room of a patch's drawing, as a share of its radius.
    static func room(_ stitching: ClothPatch.Stitching) -> Double {
        switch stitching {
${cases(STITCHINGS.map(([name, stitching]) => [name, number(patchRoom(stitching))]))}
        }
    }

    /// How far under the patch's middle its drawing is sewn, as a share of its radius.
    static func drop(_ shape: ClothPatch.Shape) -> Double {
        switch shape {
${cases(SHAPES.map((shape) => [shape, number(patchDrop(shape))]))}
        }
    }
}

extension ClothFlatRules {
    /// A patch's edge as shares of its radius, clockwise from the right, all around by equal turns.
    static func edge(_ shape: ClothPatch.Shape, scalloped: Bool) -> [Double] {
        switch shape {
${cases(SHAPES.map((shape) => [shape, `scalloped ? ${shape}Scallop : ${shape}Edge`]))}
        }
    }

    /// Where each lobe of a scallop begins, in turns from the right, clockwise. The first is the one at the top.
    static func lobes(_ shape: ClothPatch.Shape) -> [Double] {
        switch shape {
${cases(SHAPES.map((shape) => [shape, `${shape}Lobes`]))}
        }
    }
${SHAPES.map((shape) => `    static let ${shape}Edge: [Double] = ${list(edgeOf(shape, false))}\n    static let ${shape}Scallop: [Double] = ${list(edgeOf(shape, true))}\n    static let ${shape}Lobes: [Double] = ${list(scallopOf(shape))}`).join("\n")}
}
`
}
