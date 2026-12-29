import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1728: the Path's mark for a moment that carries a voice note: the waveform
    /// glyph at the end of an entry's meta line and in a photo card's rail. The rows
    /// are the fixture week's own moments with a voice added, an unnamed one among
    /// them (it reads "untitled", as an unnamed photo moment does). Android: the
    /// Path row screenshots.
    @Suite("Path voice references")
    @MainActor
    struct PathVoiceReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func voiceMark(scheme: ReferenceScheme) async throws {
            await ReferenceImage.renderStonesAndSave(try await rows(), named: "voice-mark",
                                                     config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
        }

        @Test
        func voiceMarkAx2() async throws {
            await ReferenceImage.renderStonesAndSave(try await rows(), named: "voice-mark",
                                                     config: ReferenceConfig(scheme: .paper,
                                                     dynamicType: .accessibility2))
        }

        /// The mark rides inside the line it joins: a row with a voice is as tall as the same row without.
        /// Only moments with a photo: an object with no photo is drawn as its proposal (a cassette with a
        /// voice, a tag or a telegram without), pebble or not, so its two rows differ by design. A photo
        /// fixes the model whatever the voice: an old print (1), a tag (4), an instant (9, a pebble; 15, bare).
        @Test(arguments: [DynamicTypeSize.large, .accessibility2])
        func theMarkNeverGrowsTheRow(size: DynamicTypeSize) async throws {
            let context = try await Self.context()
            for number in [1, 4, 9, 15] {
                let plain = try Self.moment(number, hasVoice: false)
                let voiced = try Self.moment(number, hasVoice: true)
                let config = ReferenceConfig(scheme: .paper, dynamicType: size)
                let without = try #require(ReferenceImage.render(Self.row(plain, context), config: config, locale: .en))
                let with = try #require(ReferenceImage.render(Self.row(voiced, context), config: config, locale: .en))
                #expect(with.height == without.height, "fixture moment \(number) at \(size)")
            }
        }

        // MARK: - Rows

        /// An entry with a name, an unnamed bare moment (an unsealed object: a cassette with its voice),
        /// a card, each with a voice, then the same entry without one.
        private func rows() async throws -> some View {
            let context = try await Self.context()
            let named = try Self.moment(8, hasVoice: true)
            let unnamed = try Self.moment(14, unnamed: true, hasVoice: true)
            let card = try Self.moment(9, hasVoice: true)
            let plain = try Self.moment(8, hasVoice: false)
            return VStack(alignment: .leading, spacing: 18) {
                Self.row(named, context)
                Self.row(unnamed, context)
                Self.row(card, context)
                Self.row(plain, context)
            }
            .padding(.vertical, 24)
            .background(Color.pebbles.surface)
            .environment(\.spineSnapSource, SpineFixturePhotos.source)
        }

        private static func context() async throws -> SpineFeedContext {
            let model = await SpineFixtureWeek.model()
            let page = try #require(model.page(for: SpineFixtureWeek.weekStart))
            return SpineFixtureWeek.context(model, page: page)
        }

        private static func row(_ moment: MomentSummary, _ context: SpineFeedContext) -> some View {
            SpinePebble(moment: moment, context: context, slotFocus: nil)
                .environment(\.spineSnapSource, SpineFixturePhotos.source)
        }

        /// A fixture week's moment by its number (the fixture ids end in it), with or without a voice.
        private static func moment(_ number: Int, unnamed: Bool = false, hasVoice: Bool) throws -> MomentSummary {
            let suffix = String(format: "%012ld", number)
            let base = try #require(SpineFixtureWeek.moments.first { $0.id.uuidString.hasSuffix(suffix) })
            return MomentSummary(id: base.id, name: unnamed ? nil : base.name, happenedAt: base.happenedAt,
                                 createdAt: base.createdAt, firstSnapPath: base.firstSnapPath, pebble: base.pebble,
                                 hasVoice: hasVoice)
        }
    }
}
