import SwiftUI
@testable import Pebbles

/// The moments every model's references draw (#1751, shared by the model
/// suites): three photos at 2:3, 1:1 and 3:2 from the Spine fixture week (a
/// neutral soft, a dark rough and a bright faceted pebble, as board l1), two
/// photo-less moments (words, voice), the longest case (a 120-character title,
/// eight souls), an emoji-only title and a pebble without a glyph. Fixed ids,
/// a fixed date, the fixture's souls and their marks.
@MainActor
enum ObjectReferenceFixtures {
    enum Photo: String, CaseIterable, Sendable {
        case portrait, square, landscape

        /// The Spine fixture's photo of this shape.
        var path: String {
            switch self {
            case .portrait: "fixture/snap-seawall-portrait.jpg"
            case .square: "fixture/snap-flag-march.jpg"
            case .landscape: "fixture/snap-forest-crew.jpg"
            }
        }

        /// The ratio the fixture week declares for the photo (2:3, 1:1, 3:2), as a primed aspect cache gives it.
        var ratio: CGFloat? { SpineFixtureWeek.photos[path]?.ratio }

        fileprivate var title: String {
            switch self {
            case .portrait: "Mara on the seawall"
            case .square: "The last evening"
            case .landscape: "Forest walk, all of us"
            }
        }

        fileprivate var positiveness: Int {
            switch self {
            case .portrait: 0
            case .square: -1
            case .landscape: 1
            }
        }

        fileprivate var emotion: String {
            switch self {
            case .portrait: "peaceful"
            case .square: "sad"
            case .landscape: "joyful"
            }
        }

        fileprivate var souls: Int {
            switch self {
            case .portrait: 1
            case .square: 2
            case .landscape: 4
            }
        }

        fileprivate var glyph: String {
            switch self {
            case .portrait: "Mara on the seawall"
            case .square: "Grandma’s call went quiet"
            case .landscape: "Forest walk, all of us"
            }
        }
    }

    // MARK: - Snapshots

    /// One of the three photos at `intensity` (1 draws the narrowest on the Path).
    /// With `pebble` false, the same moment before it became a pebble: unsealed.
    static func photo(_ photo: Photo, intensity: Int = 2, pebble: Bool = true) -> MomentObjectSnapshot {
        snapshot(id: 1 + (Photo.allCases.firstIndex(of: photo) ?? 0), name: photo.title, photo: photo,
                 positiveness: photo.positiveness, intensity: intensity, emotion: photo.emotion,
                 glyphFrom: photo.glyph, souls: photo.souls, pebble: pebble)
    }

    static var noPhotoWords: MomentObjectSnapshot { noPhotoWords(pebble: true) }

    static func noPhotoWords(pebble: Bool) -> MomentObjectSnapshot {
        snapshot(id: 10, name: "Said no to the extra project", photo: nil, positiveness: 0, intensity: 2,
                 emotion: "proud", glyphFrom: "Said no to the extra project", souls: 0,
                 excerpt: MomentExcerpt.make(note), pebble: pebble)
    }

    static var noPhotoVoice: MomentObjectSnapshot { noPhotoVoice(pebble: true) }

    static func noPhotoVoice(pebble: Bool) -> MomentObjectSnapshot {
        snapshot(id: 11, name: "Grandma’s call went quiet", photo: nil, positiveness: -1, intensity: 2,
                 emotion: "sad", glyphFrom: "Grandma’s call went quiet", souls: 0, hasVoice: true, pebble: pebble)
    }

    /// Part C2: the three photos, words and a voice, sealed or unsealed, in a
    /// fixed order, so the sealed and unsealed lists pair up moment by moment.
    static func coverage(pebble: Bool) -> [MomentObjectSnapshot] {
        Photo.allCases.map { photo($0, pebble: pebble) } + [noPhotoWords(pebble: pebble), noPhotoVoice(pebble: pebble)]
    }

    /// A 120-character title and eight souls, on the landscape photo.
    static var longest: MomentObjectSnapshot {
        snapshot(id: 12, name: longTitle, photo: .landscape, positiveness: 1, intensity: 3, emotion: "joyful",
                 glyphFrom: "Forest walk, all of us", souls: 8, excerpt: MomentExcerpt.make(note))
    }

    /// The longest case on a model that takes no photo, or takes one optionally: a
    /// 120-character title, eight souls and a full 160-character excerpt.
    static func longest(photo: Photo?) -> MomentObjectSnapshot {
        snapshot(id: 15, name: longTitle, photo: photo, positiveness: 1, intensity: 3, emotion: "joyful",
                 glyphFrom: "Forest walk, all of us", souls: 8, excerpt: MomentExcerpt.make(note + " " + note))
    }

    /// A moment of words alone (the telegram's): its title, its note cut as the
    /// database cuts it, and the first `souls` of the picnic's souls. Ids from 20.
    static func words(id: Int, name: String?, note: String?, souls: Int = 0, positiveness: Int = 0,
                      emotion: String = "peaceful") -> MomentObjectSnapshot {
        snapshot(id: 20 + id, name: name, photo: nil, positiveness: positiveness, intensity: 2, emotion: emotion,
                 glyphFrom: "Said no to the extra project", souls: souls, excerpt: MomentExcerpt.make(note))
    }

    /// A moment with a voice (the cassette's): its title, the first `souls` of
    /// the picnic's souls, and a photo when given (a cassette refuses it). Ids from 30.
    static func voice(id: Int, name: String?, souls: Int = 0, photo: Photo? = nil, positiveness: Int = -1,
                      emotion: String = "sad", glyphFrom: String? = "Grandma’s call went quiet")
        -> MomentObjectSnapshot {
        snapshot(id: 30 + id, name: name, photo: photo, positiveness: positiveness, intensity: 2, emotion: emotion,
                 glyphFrom: glyphFrom, souls: souls, hasVoice: true)
    }

    static var emojiTitle: MomentObjectSnapshot {
        snapshot(id: 13, name: "🎉🎉🎉", photo: .landscape, positiveness: 1, intensity: 2, emotion: "joyful",
                 glyphFrom: "Forest walk, all of us", souls: 2)
    }

    /// "Bruno asleep on my feet": a pebble the fixture leaves without a glyph.
    static var noGlyph: MomentObjectSnapshot {
        snapshot(id: 14, name: "Bruno asleep on my feet", photo: .portrait, positiveness: 0, intensity: 1,
                 emotion: "peaceful", glyphFrom: nil, souls: 1)
    }

    static let longTitle = String(repeating: "We took the long way round the harbour and ", count: 3)
        .prefix(120).trimmingCharacters(in: .whitespaces)

    private static let note = """
        We walked until the path ran out, then sat on the rocks and shared the last of the bread. \
        Nobody said much, and that was the best part of the day.
        """

    /// Saturday 11 July 2026, 22:40 in Paris.
    static let date = ISO8601Flexible.parse("2026-07-11T22:40:00+02:00") ?? .distantPast

    /// The picnic's fourteen souls: Mara, Elio, Nadia, Jules, Bruno, then the neighbours.
    private static var allSouls: [PathSoul] {
        SpineFixtureWeek.moments.first { $0.name?.hasPrefix("Picnic") == true }?.pebble?.souls ?? []
    }

    private static func emotion(_ slug: String) -> EmotionRef? {
        SpineFixtureWeek.moments.lazy.compactMap { $0.pebble?.emotion }.first { $0.slug == slug }
    }

    static func palette(_ snapshot: MomentObjectSnapshot) -> EmotionPalette? {
        snapshot.emotion.flatMap { SpineFixtureWeek.palettes[$0.id] }
    }

    static func families(_ snapshot: MomentObjectSnapshot) -> [String] {
        [snapshot.emotion, snapshot.secondaryEmotion].compactMap { SpineFixtureWeek.family(of: $0) }
    }

    // swiftlint:disable:next function_parameter_count
    private static func snapshot(
        id: Int, name: String?, photo: Photo?, positiveness: Int, intensity: Int, emotion slug: String,
        glyphFrom moment: String?, souls: Int, excerpt: String? = nil, hasVoice: Bool = false, skin: String? = nil,
        pebble hasPebble: Bool = true
    ) -> MomentObjectSnapshot {
        let momentId = UUID(uuidString: String(format: "00000000-0000-4000-F0B2-%012ld", id)) ?? UUID()
        let glyph = moment.flatMap { title in SpineFixtureWeek.moments.first { $0.name == title }?.pebble?.glyph }
        let pebble = MomentSummary.PebbleSummary(
            id: momentId, intensity: intensity, positiveness: positiveness, visibility: .private,
            emotion: emotion(slug), glyph: glyph, souls: Array(allSouls.prefix(souls)), skin: skin)
        let summary = MomentSummary(id: momentId, name: name, happenedAt: date, createdAt: date,
                                    firstSnapPath: photo?.path, pebble: hasPebble ? pebble : nil, hasVoice: hasVoice,
                                    excerpt: excerpt)
        return MomentObjectSnapshot(summary: summary, ratio: photo?.ratio)
    }

    // MARK: - Widths

    /// The Path's column at the reference width, as `SpineCard` is given it.
    static let column = SpineLayout.column(width: ReferenceConfig.phoneWidth)

    /// The width `SpineCard` gives `model` on the Path for this snapshot.
    static func pathWidth(for model: any MomentObject.Type, _ snapshot: MomentObjectSnapshot) -> CGFloat {
        ObjectSizes.pathWidth(aspect: model.aspect(for: snapshot), intensity: snapshot.intensity, column: column)
    }

    /// The held card's width at the reference width.
    static let openedWidth = ObjectSizes.openedWidth(available: ReferenceConfig.phoneWidth)

    // MARK: - Drawing

    static func context(_ snapshot: MomentObjectSnapshot, form: MomentObjectForm,
                        markLanding: Double = 1) -> MomentObjectContext {
        var context = MomentObjectContext(palette: palette(snapshot), families: families(snapshot),
                                          soulNames: SpineFixtureWeek.soulNames,
                                          soulGlyphs: SpineFixtureWeek.soulGlyphs, soulOrder: [], form: form)
        context.markLanding = markLanding
        return context
    }

    /// `model` drawing `snapshot` at `width` on the page's ground, with room
    /// around it for its shadow (by default 12 % of the width in whole
    /// points, at least 28 pt, so a deep shadow is not clipped and the object
    /// stays on the pixel grid), the fixture photos in place of the network,
    /// and its dates in `dateLocale` (`ReferenceImage` pins the zone, Paris),
    /// whatever the recording machine's region and clock.
    /// The snapshot's skin does not matter: the model is passed.
    static func render(_ model: any MomentObject.Type, _ snapshot: MomentObjectSnapshot, width: CGFloat,
                       form: MomentObjectForm = .path, padding: CGFloat? = nil,
                       dateLocale: Locale = dateLocale, markLanding: Double = 1) -> some View {
        MomentObjects.view(model, snapshot: snapshot, width: width,
                           context: context(snapshot, form: form, markLanding: markLanding))
            .padding(.vertical, padding ?? max(28, (width * 0.12).rounded(.up)))
            .frame(maxWidth: .infinity)
            .background(Color.pebbles.surface)
            .environment(\.spineSnapSource, SpineFixturePhotos.source)
            .environment(\.objectDateLocale, dateLocale)
    }

    /// The references' date locale: the app's language, day first, on a twenty-four-hour clock.
    static let dateLocale = SpineStrings.dateLocale(app: SpineStrings.appLocale, device: Locale(identifier: "en_GB"))
}
