import Foundation
import Testing
@testable import Pebbles

// The sentence over the page.
extension EditPebbleModelTests {
    @Test func backFromTheQuestionOpenedReturnsToThePage() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .polarity)
        #expect(model.isOpen && model.openedAt == .polarity && model.sentence.question == .polarity)
        phone.wait()
        await model.answer(.polarity(0))
        #expect(model.sentence.question == .emotion)
        phone.wait()
        model.goBack()
        #expect(model.isOpen && model.sentence.question == .polarity)
        phone.wait()
        model.goBack()
        #expect(!model.isOpen)
        #expect(model.draft.positiveness == 0, "going back erases nothing")
    }

    @Test func closingWhileAnAnswerSettlesKeepsItAndGoesNoFurther() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .duration)
        phone.wait()
        phone.whileSettling = { model.closeSentence() }
        await model.answer(.duration(1))
        #expect(!model.isOpen)
        #expect(model.draft.intensity == 1)
        #expect(model.sentence.question == .duration)
    }

    @Test("Save takes the place of Validate: the second of two quick taps saves nothing")
    func aDoubleTapOnValidateDoesNotSave() async throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .emotion)
        phone.wait()
        model.send(.emotion(calm))
        phone.wait()
        model.send(.validate)
        #expect(model.sentence.question == .domain)
        #expect(await model.save() == nil)
        #expect(phone.server.completions.isEmpty)
        phone.wait()
        #expect(await model.save() == .written(karma: 1))
    }

    @Test func aDoubleTapOnACellPicksItOnce() throws {
        let phone = phone()
        let model = try phone.edit()
        model.open(at: .emotion)
        phone.wait()
        model.send(.emotion(calm))
        phone.wait(120)
        model.send(.emotion(calm))
        #expect(model.draft.emotionIds == [joy])
        model.send(.emotion(fear))
        #expect(model.draft.emotionIds == [joy, fear])
    }
}
