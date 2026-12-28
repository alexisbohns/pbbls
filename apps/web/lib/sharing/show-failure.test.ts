import { describe, expect, it } from "vitest"
import { MomentWriteError, SharingUnconfirmedError } from "@/lib/data/moment-write-error"
import { showFailureOf } from "./show-failure"

const refusal = (message: string) => new MomentWriteError("set_moment_audience", { message, code: "P0001" })

describe("showFailureOf", () => {
  it("says nothing changed only when the server said no", () => {
    expect(showFailureOf(refusal("boom"), false)).toEqual({ sharing: "error" })
    expect(showFailureOf(refusal("moment_not_found"), false)).toEqual({ error: "momentNotFound" })
  })

  it("claims nothing once an answer was lost, even after a later no", () => {
    expect(showFailureOf(new SharingUnconfirmedError(), false)).toEqual({ sharing: "keptUnchecked" })
    expect(showFailureOf(refusal("boom"), true)).toEqual({ sharing: "keptUnchecked" })
  })
})
