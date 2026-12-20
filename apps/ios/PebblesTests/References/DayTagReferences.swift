import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The open Path's day tags, one image per style: Monday 14 December
    /// 2026, Wednesday 16, and the longest weekday name with two digits
    /// (Wednesday 30), by day and by night, in English and French, and at the
    /// accessibility size, where the tag stands straight. A still day draws
    /// the same tag: no still word is written.
    @Suite("Day tag references")
    @MainActor
    struct DayTagReferences {
        static let monday = Vectors.local(2026, 11, 14)
        static let wednesday = Vectors.local(2026, 11, 16)
        static let longest = Vectors.local(2026, 11, 30)

        static func column(_ style: DayTagStyle) -> some View {
            VStack(spacing: 36) {
                DayTag(style: style, date: monday)
                DayTag(style: style, date: wednesday)
                DayTag(style: style, date: longest)
            }
            .padding(.vertical, 32)
            .padding(.horizontal, SpineLayout.Open.margin)
            .frame(maxWidth: .infinity)
            .background(Color.pebbles.surface)
        }

        @Test(arguments: DayTagStyle.allCases)
        func tags(_ style: DayTagStyle) {
            for scheme in [ReferenceScheme.paper, .night] {
                ReferenceImage.renderAndSave(Self.column(style), named: "day-tag-\(style.rawValue)",
                                             config: ReferenceConfig(scheme: scheme, locales: [.en, .fr]))
            }
        }

        @Test(arguments: DayTagStyle.allCases)
        func tagsAccessibility(_ style: DayTagStyle) {
            ReferenceImage.renderAndSave(Self.column(style), named: "day-tag-\(style.rawValue)",
                                         config: ReferenceConfig(scheme: .paper, locales: [.en, .fr],
                                                                 dynamicType: .accessibility2))
        }
    }
}
