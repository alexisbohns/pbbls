import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// #1751: the hosts draw a model that brings its own ground, here the test
    /// stub (`BareStubObject`, a 1 pt outline at 3:2), with no card shell. On the
    /// Path at intensity 1 (no photo), 2 and 3 (`ObjectSizes.pathWidth` in the
    /// 293 pt column); opened, the recto bare at the held card's width, and
    /// turned (progress 1), the verso in its own shell at that same width.
    @Suite("Object host references")
    @MainActor
    struct ObjectHostReferences {
        @Test(arguments: ReferenceScheme.allCases)
        func spineStub(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(SpineStubs(), named: "spine-stub", config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func heldStubRecto(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(held(progress: 0), named: "held-stub-recto",
                                         config: ReferenceConfig(scheme: scheme))
        }

        @Test(arguments: ReferenceScheme.allCases)
        func heldStubVerso(scheme: ReferenceScheme) {
            ReferenceImage.assertMatches(held(progress: 1), named: "held-stub-verso",
                                         config: ReferenceConfig(scheme: scheme))
        }

        private func held(progress: Double) -> some View {
            HeldCardStill(detail: HeldCardFixtures.f1, progress: progress, showsBlocks: false,
                          model: BareStubObject.self)
        }
    }
}

/// Three Spine slots drawing the stub, as `SpinePebble` places a card in the column.
private struct SpineStubs: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            ForEach([HeldCardFixtures.f3, HeldCardFixtures.f1, HeldCardFixtures.f2], id: \.id) { detail in
                let moment = MomentSummary(detail: detail)
                SpineCard(moment: moment, emotion: HeldCardFixtures.joy,
                          ratio: moment.firstSnapPath.flatMap(HeldCardFixtures.ratio),
                          column: SpineLayout.column(width: ReferenceConfig.phoneWidth), soulNames: [:],
                          soulGlyphs: [:], soulOrder: [], model: BareStubObject.self)
                    .padding(.leading, SpineLayout.colX)
            }
        }
        .padding(.vertical, 24)
        .frame(width: ReferenceConfig.phoneWidth, alignment: .leading)
        .background(Color.pebbles.surface)
        .environment(\.spineSnapSource, SpineFixturePhotos.source)
    }
}
