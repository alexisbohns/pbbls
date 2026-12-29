#if DEBUG
import SwiftUI

/// The nine Spine stones (size × polarity), one family each polarity, then the blank
/// stone, at their phone widths with their rings and halo: the lab's gallery and
/// the `gallery` / `midPress` references. `pressable` makes each one a button.
struct SpineStoneGallery: View {
    var pressable = false
    var frozenAt: Double?
    /// The same stone with six seeds: the crust varies by pebble (`seeds` reference).
    var seeds = false

    var body: some View {
        VStack(spacing: 28) {
            if seeds {
                // Two rows of three: six 80 pt cells do not fit across 393 pt.
                ForEach(0..<2, id: \.self) { row in
                    HStack(spacing: 28) {
                        ForEach(0..<3, id: \.self) { column in
                            SpineStoneCell(valence: .neutralLarge, isBlank: false,
                                           id: Self.id(10 + row * 3 + column),
                                           pressable: pressable, frozenAt: frozenAt)
                        }
                    }
                }
            } else {
                ForEach(ValenceSizeGroup.allCases) { size in
                    HStack(spacing: 28) {
                        ForEach(ValencePolarity.allCases, id: \.self) { polarity in
                            if let valence = Valence.allCases.first(where: {
                                $0.sizeGroup == size && $0.polarity == polarity
                            }) {
                                SpineStoneCell(valence: valence, isBlank: false,
                                               id: Self.id(valence.intensity * 3 + valence.positiveness),
                                               pressable: pressable, frozenAt: frozenAt)
                            }
                        }
                    }
                }
                HStack(spacing: 28) {
                    SpineStoneCell(valence: .neutralMedium, isBlank: true, id: Self.id(99),
                                   pressable: pressable, frozenAt: frozenAt)
                }
            }
        }
        .padding(.vertical, 56)
        .frame(maxWidth: .infinity)
        .background(Color.pebbles.surface)
    }

    /// Fixed ids, so the lab and the references draw the same stones every time.
    private static func id(_ number: Int) -> UUID {
        UUID(uuidString: String(format: "00000000-0000-4000-d000-%012ld", number)) ?? UUID()
    }
}

private struct SpineStoneCell: View {
    let valence: Valence
    let isBlank: Bool
    let id: UUID
    let pressable: Bool
    let frozenAt: Double?

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var press: StonePress?

    var body: some View {
        let family = switch valence.polarity {
        case .lowlight: "sadness"
        case .neutral: "peace"
        case .highlight: "joy"
        }
        let stone = SpineStone(valence: valence, glyph: nil, families: [family], isBlank: isBlank, id: id,
                               press: press, frozenAt: frozenAt)
            .frame(width: 80, height: 80)
        if pressable {
            Button {
                TapHaptics.play(.selection)
                press = .next(after: press, still: reduceMotion, now: .now)
            } label: {
                stone
            }
            .buttonStyle(.plain)
            .stonePressLifetime($press)
            .accessibilityLabel(Text(verbatim: isBlank ? "blank" : "\(valence)"))
        } else {
            stone
        }
    }
}
#endif
