import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the telegram (boards h7 and k2). Eight images, for the
    /// repository's weight: one-, two- and four-strip messages at the Path's
    /// width by day, the four strips at the opened width, two strips by night,
    /// the overflow (a 120-character title over a full 160-character excerpt,
    /// eight souls), eight souls in the "To" row, and right-to-left words on
    /// the opened form. A moment with a title and no note never draws as a
    /// telegram (`needs`), so it has no image.
    @Suite("Telegram object references")
    @MainActor
    struct TelegramObjectReferences {
        static let oneLine = ObjectReferenceFixtures.words(id: 1, name: "A sleepless night", note: "Awake.")
        static let twoLines = ObjectReferenceFixtures.words(
            id: 2, name: "She said yes", note: "Lunch on Sunday at Mum’s to celebrate.", souls: 1,
            positiveness: 1, emotion: "joyful")
        static let fourLines = ObjectReferenceFixtures.words(
            id: 3, name: "Three twelve and still awake", note: Self.night, souls: 3, positiveness: -1,
            emotion: "sad")
        static let eightSouls = ObjectReferenceFixtures.words(
            id: 4, name: "She said yes", note: "Lunch on Sunday at Mum’s to celebrate.", souls: 8,
            positiveness: 1, emotion: "joyful")
        static let hebrew = ObjectReferenceFixtures.words(
            id: 5, name: "לילה בלי שינה", note: "עדיין ער בשלוש ועשרים. ספרתי נשימות כמו שלמדתי, וזה לא עזר.",
            souls: 2, positiveness: -1, emotion: "sad")

        private static let night = """
            I counted my breaths the way the physio taught me, four, seven, eight. It did nothing. \
            Then I got up, made tea and opened the window on the silent street.
            """

        @Test func telegramOneLine() {
            onPath(Self.oneLine, named: "telegram-one-line-path", scheme: .paper)
        }

        @Test func telegramTwoLines() {
            onPath(Self.twoLines, named: "telegram-two-lines-path", scheme: .paper)
        }

        @Test func telegramFourLines() {
            onPath(Self.fourLines, named: "telegram-four-lines-path", scheme: .paper)
        }

        @Test func telegramOpened() {
            let view = ObjectReferenceFixtures.render(TelegramObject.self, Self.fourLines,
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened,
                                                      padding: Self.room)
            ReferenceImage.renderAndSave(view, named: "telegram-four-lines-opened",
                                         config: ReferenceConfig(scheme: .paper))
        }

        @Test func telegramNight() {
            onPath(Self.twoLines, named: "telegram-two-lines-path", scheme: .night)
        }

        @Test func telegramOverflow() {
            onPath(ObjectReferenceFixtures.longest(photo: nil), named: "telegram-overflow", scheme: .paper)
        }

        @Test func telegramEightSouls() {
            onPath(Self.eightSouls, named: "telegram-eight-souls", scheme: .paper)
        }

        @Test func telegramRTL() {
            let view = ObjectReferenceFixtures.render(TelegramObject.self, Self.hebrew,
                                                      width: ObjectReferenceFixtures.openedWidth, form: .opened,
                                                      padding: Self.room)
                .environment(\.layoutDirection, .rightToLeft)
            ReferenceImage.renderAndSave(view, named: "telegram-rtl", config: ReferenceConfig(scheme: .paper))
        }

        /// The form's deep shadow falls past the fixtures' default room.
        private static let room: CGFloat = 40

        /// At the width `SpineCard` gives the telegram on the Path.
        private func onPath(_ snapshot: MomentObjectSnapshot, named name: String, scheme: ReferenceScheme,
                            sourceLocation: SourceLocation = #_sourceLocation) {
            let width = ObjectReferenceFixtures.pathWidth(for: TelegramObject.self, snapshot)
            let view = ObjectReferenceFixtures.render(TelegramObject.self, snapshot, width: width, form: .path,
                                                      padding: Self.room)
            ReferenceImage.renderAndSave(view, named: name, config: ReferenceConfig(scheme: scheme),
                                         sourceLocation: sourceLocation)
        }
    }
}
