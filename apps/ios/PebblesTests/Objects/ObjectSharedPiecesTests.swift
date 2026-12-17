import SwiftUI
import Testing
@testable import Pebbles

/// #1751: the pieces every model shares (Forms): the title it writes, the
/// raster's room derived from its shadows, and the once-per-model log of a
/// bad aspect.
@Suite("Object shared pieces")
@MainActor
struct ObjectSharedPiecesTests {
    private static func snapshot(name: String?, emotion: Bool = true) -> MomentObjectSnapshot {
        ObjectSpeechTests.snapshot(name: name, emotion: emotion)
    }

    @Test("the title is the trimmed name, then the emotion, then untitled")
    func titleFallsBack() {
        let en = Locale(identifier: "en")
        #expect(ObjectWords.title(Self.snapshot(name: "  Le toit \n"), locale: en) == "Le toit")
        #expect(ObjectWords.title(Self.snapshot(name: "   "), locale: en) == "Joy")
        #expect(ObjectWords.title(Self.snapshot(name: nil, emotion: false), locale: en) == "Untitled")
        #expect(ObjectWords.isTitled(Self.snapshot(name: "Le toit")))
        #expect(!ObjectWords.isTitled(Self.snapshot(name: " \n")))
        #expect(!ObjectWords.isTitled(Self.snapshot(name: nil)))
    }

    @Test("the room holds every shadow's reach, the same on both sides")
    func roomFromShadows() {
        let layers = [
            ObjectShadowLayer(opacity: 0.8, radius: 0.1, y: 0.2),
            ObjectShadowLayer(opacity: 0.4, radius: 0.65, y: 0.7),
            ObjectShadowLayer(opacity: 1, radius: 3.65, x: 1, y: 4.7, inset: 3.3)
        ]
        let room = ObjectShadowLayer.room(for: layers, u: 2, extra: EdgeInsets(top: 1, leading: 0, bottom: 0,
                                                                               trailing: 0))
        let reach = ObjectShadowLayer.reach
        #expect(abs(room.bottom - 2 * (reach * 3.65 + 4.7 - 3.3)) < 0.0001)
        #expect(abs(room.top - (2 * max(reach * 0.65 - 0.7, reach * 3.65 - 4.7 - 3.3) + 1)) < 0.0001)
        #expect(room.leading == room.trailing)
        #expect(abs(room.leading - 2 * (reach * 3.65 + 1 - 3.3)) < 0.0001)
        // A contact line is a fill: it reaches only as far as it is offset.
        let contact = ObjectShadowLayer.room(for: [ObjectShadowLayer(opacity: 1, radius: 0.1, y: 0.2)], u: 1)
        #expect(layers[0].isContact && !layers[1].isContact)
        #expect(contact.top == 0 && abs(contact.bottom - 0.2) < 0.0001 && contact.leading == 0)
    }

    @Test("a bad aspect is logged once per model")
    func badAspectLogsOnce() {
        let slug = "test-\(UUID().uuidString)"
        #expect(ObjectSizes.firstBadAspect(slug))
        #expect(!ObjectSizes.firstBadAspect(slug))
        _ = ObjectSizes.pathWidth(aspect: .nan, intensity: 2, column: 361, slug: slug)
        #expect(!ObjectSizes.firstBadAspect(slug))
    }
}
