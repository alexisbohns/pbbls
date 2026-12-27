import { describe, expect, it } from "vitest"
import { outlineOf } from "@pbbls/stones/outline"
import { silhouetteOf } from "./silhouette"

// The phone's flat outline is `outlineOf`: the same moment must give the same shape on both.
describe("silhouetteOf", () => {
  const families = [["joy"], ["sadness", "anger"], ["wonder", "peace"], []]

  it.each([1, 2, 3].flatMap((intensity) => [-1, 0, 1].map((positiveness) => ({ intensity, positiveness }))))(
    "is the phone's outline at intensity $intensity, positiveness $positiveness",
    (moment) => {
      for (const list of families) {
        const { points, colour } = outlineOf({ ...moment, families: list })
        const path = `M${points.map(([x, y]) => `${x.toFixed(3)} ${y.toFixed(3)}`).join("L")}Z`
        expect(silhouetteOf({ ...moment, families: list })).toEqual({ path, colour })
      }
    },
  )
})
