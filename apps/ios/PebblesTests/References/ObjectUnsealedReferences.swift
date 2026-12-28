import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// Part C2 (#1796): the objects of a moment with no pebble yet, drawn
    /// without their pebble's mark and with its room kept: the instant (square
    /// photo), the old print, the tag with and without a photo, the telegram
    /// and the cassette, by day and by night, at the Path's width and opened.
    /// Then the mark landing at 0.3 and 0.6 (the press) on the instant and the
    /// tag, at the Path's width by day.
    @Suite("Object unsealed references")
    @MainActor
    struct ObjectUnsealedReferences {
        @Test(arguments: UnsealedCase.allCases, [ReferenceScheme.paper, .night])
        func unsealedPath(_ item: UnsealedCase, scheme: ReferenceScheme) async {
            let snapshot = item.snapshot(pebble: false)
            let width = ObjectReferenceFixtures.pathWidth(for: item.model, snapshot)
            await save(item.model, snapshot, width: width, form: .path, named: "unsealed-\(item.rawValue)-path",
                 scheme: scheme)
        }

        @Test(arguments: UnsealedCase.allCases, [ReferenceScheme.paper, .night])
        func unsealedOpened(_ item: UnsealedCase, scheme: ReferenceScheme) async {
            await save(item.model, item.snapshot(pebble: false), width: ObjectReferenceFixtures.openedWidth,
                 form: .opened, named: "unsealed-\(item.rawValue)-opened", scheme: scheme)
        }

        @Test(arguments: [UnsealedCase.instant, .tagPhoto], [0.3, 0.6])
        func landing(_ item: UnsealedCase, progress: Double) async {
            let snapshot = item.snapshot(pebble: true)
            let width = ObjectReferenceFixtures.pathWidth(for: item.model, snapshot)
            await save(item.model, snapshot, width: width, form: .path,
                 named: "landing-\(item.rawValue)-\(Int(progress * 100))", scheme: .paper, markLanding: progress)
        }

        /// The tag's deep shadow falls further than the fixtures' default room.
        private static let tagRoom: CGFloat = 44

        // swiftlint:disable:next function_parameter_count
        private func save(_ model: any MomentObject.Type, _ snapshot: MomentObjectSnapshot, width: CGFloat,
                          form: MomentObjectForm, named name: String, scheme: ReferenceScheme,
                          markLanding: Double = 1, sourceLocation: SourceLocation = #_sourceLocation) async {
            let padding = ObjectIdentifier(model) == ObjectIdentifier(TagObject.self) ? Self.tagRoom : nil
            let view = ObjectReferenceFixtures.render(model, snapshot, width: width, form: form, padding: padding,
                                                      markLanding: markLanding)
            await ReferenceImage.renderStonesAndSave(view, named: name, config: ReferenceConfig(scheme: scheme),
                                                     sourceLocation: sourceLocation)
        }
    }
}

/// The unsealed references' objects, each with the moment it draws.
enum UnsealedCase: String, CaseIterable, Sendable {
    case instant, oldPrint = "old-print", tagPhoto = "tag-photo", tagNoPhoto = "tag-no-photo"
    case telegram, cassette

    var model: any MomentObject.Type {
        switch self {
        case .instant: InstantObject.self
        case .oldPrint: OldPrintObject.self
        case .tagPhoto, .tagNoPhoto: TagObject.self
        case .telegram: TelegramObject.self
        case .cassette: CassetteObject.self
        }
    }

    @MainActor
    func snapshot(pebble: Bool) -> MomentObjectSnapshot {
        switch self {
        case .instant, .oldPrint, .tagPhoto: ObjectReferenceFixtures.photo(.square, pebble: pebble)
        case .tagNoPhoto, .telegram: ObjectReferenceFixtures.noPhotoWords(pebble: pebble)
        case .cassette: ObjectReferenceFixtures.noPhotoVoice(pebble: pebble)
        }
    }
}
