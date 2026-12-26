import { describe, expect, it } from "vitest"
import { picturesToDrop, type PictureNote } from "./picture-store"

const note = (key: string, usedAt: number, bytes = 10, version = "new"): PictureNote => ({ key, usedAt, bytes, version })

describe("picturesToDrop", () => {
  it("drops the pictures of another engine, whatever the room", () => {
    expect(picturesToDrop([note("a", 1), note("b", 9, 10, "old")], "new", 1000)).toEqual(["b"])
  })

  it("keeps everything within the budget", () => {
    expect(picturesToDrop([note("a", 1), note("b", 2)], "new", 20)).toEqual([])
  })

  it("over it, drops the longest unseen until a fifth is free", () => {
    const notes = [note("c", 3), note("a", 1), note("e", 5), note("b", 2), note("d", 4)]
    expect(picturesToDrop(notes, "new", 40)).toEqual(["a", "b"])
  })
})
