import { describe, expect, it } from "vitest"
import {
  emptySentence,
  firstQuestion,
  initialSentenceState,
  isSentenceComplete,
  SENTENCE_STEPS,
  sentenceReducer,
  type SentenceAction,
  type SentenceDraft,
  type SentenceState,
} from "./sentence"

function draft(overrides: Partial<SentenceDraft> = {}): SentenceDraft {
  return { ...emptySentence(), ...overrides }
}

function answered(overrides: Partial<SentenceDraft> = {}): SentenceDraft {
  return draft({ intensity: 2, positiveness: 1, emotionIds: ["e1"], domainIds: ["d1"], ...overrides })
}

function at(step: SentenceState["step"], d: SentenceDraft = answered(), list: SentenceState["list"] = null): SentenceState {
  return { draft: d, step, list }
}

function run(state: SentenceState, ...actions: SentenceAction[]): SentenceState {
  return actions.reduce(sentenceReducer, state)
}

describe("initialSentenceState", () => {
  it("stores nothing before an answer is accepted", () => {
    expect(initialSentenceState()).toEqual({
      draft: { intensity: null, positiveness: null, emotionIds: [], domainIds: [], collectionIds: [], pendingSoulIds: [] },
      step: "duration",
      list: null,
    })
    expect(SENTENCE_STEPS).toEqual(["duration", "polarity", "emotion", "domain", "success"])
  })

  it("takes a draft to edit", () => {
    expect(initialSentenceState(answered()).draft).toEqual(answered())
  })
})

describe("questions 1 and 2", () => {
  it("moves on when a duration or a polarity is tapped", () => {
    const first = run(initialSentenceState(), { type: "pickDuration", value: 3 })
    expect(first).toMatchObject({ step: "polarity", draft: { intensity: 3, positiveness: null } })
    const second = run(first, { type: "pickPolarity", value: -1 })
    expect(second).toMatchObject({ step: "emotion", draft: { intensity: 3, positiveness: -1 } })
  })

  it("swiping up accepts the pale default: 1, then 0", () => {
    const first = run(initialSentenceState(), { type: "swipeUp" })
    expect(first).toMatchObject({ step: "polarity", draft: { intensity: 1, positiveness: null } })
    expect(run(first, { type: "swipeUp" })).toMatchObject({ step: "emotion", draft: { intensity: 1, positiveness: 0 } })
  })

  it("swiping up keeps an answer already given", () => {
    const d = answered({ intensity: 3, positiveness: -1 })
    expect(run(at("duration", d), { type: "swipeUp" }, { type: "swipeUp" })).toEqual(at("emotion", d))
  })

  it("a second tap of the same gesture answers nothing else", () => {
    const first = run(initialSentenceState(), { type: "pickDuration", value: 3 })
    expect(run(first, { type: "pickDuration", value: 3 })).toBe(first)
    const second = run(first, { type: "pickPolarity", value: 1 })
    expect(run(second, { type: "pickPolarity", value: 1 })).toBe(second)
    expect(run(at("duration"), { type: "pickPolarity", value: 1 })).toEqual(at("duration"))
  })

  it("changing the duration or the polarity keeps the emotions", () => {
    const two = answered({ emotionIds: ["e1", "e2"] })
    expect(run(at("duration", two), { type: "pickDuration", value: 1 }).draft.emotionIds).toEqual(["e1", "e2"])
    expect(run(at("polarity", two), { type: "pickPolarity", value: -1 }).draft.emotionIds).toEqual(["e1", "e2"])
  })
})

describe("emotions and domains", () => {
  it("swiping up on the emotions and the domains opens the list", () => {
    expect(run(at("emotion"), { type: "swipeUp" })).toEqual(at("emotion", answered(), "emotion"))
    expect(run(at("domain"), { type: "swipeUp" })).toEqual(at("domain", answered(), "domain"))
  })

  it("opens the list of its question only, and closes it", () => {
    expect(run(at("emotion"), { type: "openList" }).list).toBe("emotion")
    expect(run(at("domain"), { type: "openList" }, { type: "closeList" })).toEqual(at("domain"))
    expect(run(at("duration"), { type: "openList" }).list).toBeNull()
  })

  it("tapping the chosen emotion clears it, and nothing advances", () => {
    const picked = run(at("emotion", answered({ emotionIds: [] })), { type: "toggleEmotion", id: "e2" })
    expect(picked).toEqual(at("emotion", answered({ emotionIds: ["e2"] })))
    expect(run(picked, { type: "toggleEmotion", id: "e2" })).toEqual(at("emotion", answered({ emotionIds: [] })))
  })

  it("keeps a second emotion after the first, and a third does nothing", () => {
    const two = run(at("emotion"), { type: "toggleEmotion", id: "a" })
    expect(two).toEqual(at("emotion", answered({ emotionIds: ["e1", "a"] })))
    expect(run(two, { type: "toggleEmotion", id: "b" })).toBe(two)
  })

  it("clearing the main emotion promotes the second", () => {
    const two = at("emotion", answered({ emotionIds: ["e1", "e2"] }))
    const promoted = run(two, { type: "toggleEmotion", id: "e1" })
    expect(promoted.draft.emotionIds).toEqual(["e2"])
    expect(run(promoted, { type: "toggleEmotion", id: "e1" }).draft.emotionIds).toEqual(["e2", "e1"])
  })

  it("validate goes from emotions to domains, from the emotion list too", () => {
    expect(run(at("emotion"), { type: "validate" })).toEqual(at("domain"))
    expect(run(at("emotion", answered(), "emotion"), { type: "validate" })).toEqual(at("domain"))
  })

  it("validate does nothing without an emotion", () => {
    const state = at("emotion", answered({ emotionIds: [] }), "emotion")
    expect(run(state, { type: "validate" })).toBe(state)
  })

  it("validate in the domain list returns to the sentence, never to success", () => {
    expect(run(at("domain", answered(), "domain"), { type: "validate" })).toEqual(at("domain"))
    expect(run(at("domain"), { type: "validate" })).toEqual(at("domain"))
  })

  it("a fourth domain does nothing, and the order tapped is kept", () => {
    const three = run(
      at("domain", answered({ domainIds: [] })),
      { type: "toggleDomain", id: "c" },
      { type: "toggleDomain", id: "a" },
      { type: "toggleDomain", id: "b" },
    )
    expect(three.draft.domainIds).toEqual(["c", "a", "b"])
    expect(run(three, { type: "toggleDomain", id: "d" })).toBe(three)
    expect(run(three, { type: "toggleDomain", id: "a" }).draft.domainIds).toEqual(["c", "b"])
  })
})

describe("moving back and around", () => {
  it("goes to a question, closing any list and erasing nothing", () => {
    expect(run(at("domain", answered(), "domain"), { type: "goTo", step: "duration" })).toEqual(at("duration"))
  })

  it("forgets the people once they are saved", () => {
    expect(run(at("emotion", answered({ pendingSoulIds: ["s1"] })), { type: "peopleSaved" })).toEqual(at("emotion"))
    const nobody = at("emotion")
    expect(run(nobody, { type: "peopleSaved" })).toBe(nobody)
  })

  it("hydrate opens the first question with no answer, or the domains", () => {
    const hydrate = (d: SentenceDraft) => run(at("domain", draft(), "domain"), { type: "hydrate", draft: d })
    expect(hydrate(draft())).toEqual(at("duration", draft()))
    expect(hydrate(draft({ positiveness: 1, emotionIds: ["e1"] }))).toMatchObject({ step: "duration", list: null })
    expect(hydrate(draft({ intensity: 1 })).step).toBe("polarity")
    expect(hydrate(draft({ intensity: 1, positiveness: 0 })).step).toBe("emotion")
    expect(hydrate(answered({ domainIds: [] })).step).toBe("domain")
    expect(hydrate(answered()).step).toBe("domain")
    expect(firstQuestion(answered())).toBe("domain")
  })

  it("only completed reaches success, and nothing leaves it", () => {
    expect(run(at("domain"), { type: "goTo", step: "success" })).toEqual(at("domain"))
    expect(run(at("domain"), { type: "swipeUp" }, { type: "validate" }, { type: "validate" }).step).toBe("domain")
    const done = run(at("domain", answered(), "domain"), { type: "completed" })
    expect(done).toEqual(at("success"))
    const actions: SentenceAction[] = [
      { type: "goTo", step: "duration" },
      { type: "swipeUp" },
      { type: "validate" },
      { type: "openList" },
      { type: "pickDuration", value: 1 },
      { type: "pickPolarity", value: 0 },
      { type: "toggleEmotion", id: "e9" },
      { type: "toggleDomain", id: "d9" },
      { type: "hydrate", draft: draft() },
    ]
    for (const action of actions) expect(run(done, action)).toBe(done)
  })
})

describe("isSentenceComplete", () => {
  it("needs the two answers, an emotion and a domain", () => {
    expect(isSentenceComplete(answered())).toBe(true)
    expect(isSentenceComplete(answered({ intensity: null }))).toBe(false)
    expect(isSentenceComplete(answered({ positiveness: null }))).toBe(false)
    expect(isSentenceComplete(answered({ emotionIds: [] }))).toBe(false)
    expect(isSentenceComplete(answered({ domainIds: [] }))).toBe(false)
  })

  it("accepts the several domains a legacy pebble holds", () => {
    expect(isSentenceComplete(answered({ domainIds: ["a", "b", "c", "d"] }))).toBe(true)
  })
})
