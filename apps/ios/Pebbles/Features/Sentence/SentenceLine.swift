import SwiftUI

/// One question of the sentence, with its answer on the line under it.
struct SentenceLine: View {
    enum Answer {
        /// Shown, not given: stored only when accepted (F17).
        case pale(LocalizedStringResource)
        case given(AttributedString)
    }

    let stem: LocalizedStringResource
    let answer: Answer?
    let size: CGFloat
    /// The question before the one on screen.
    var isPast = false
    /// The answer has two lines from the start, given or not: over a list, picking moves nothing at the
    /// ordinary text sizes.
    var keepsRoom = false
    /// A press on the line opens its question.
    var isLink = false

    var body: some View {
        VStack(spacing: 0) {
            Text(stem)
                .spineType(style(500))
                .underline(underlinesStem, color: Color.pebbles.outline)
                .foregroundStyle(isPast ? Color.pebbles.onSurfaceVariant : Color.pebbles.onSurface)
            switch answer {
            case .pale(let words):
                Text(words).spineType(style(400)).foregroundStyle(Color.pebbles.onSurfaceVariant)
            case .given(let words):
                Text(words)
                    .spineType(style(600))
                    .underline(isLink, color: Color.pebbles.outline)
                    .lineLimit(answerLines)
                    .foregroundStyle(isPast ? Color.pebbles.onSurfaceVariant : Color.pebbles.onSurface)
            case nil:
                if keepsRoom {
                    Text(verbatim: " ").spineType(style(600)).lineLimit(answerLines).accessibilityHidden(true)
                }
            }
        }
        .multilineTextAlignment(.center)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityElement(children: .combine)
    }

    /// With no answer to underline, the question shows that it can be pressed.
    var underlinesStem: Bool { isLink && answer == nil }

    private var answerLines: PartialRangeFrom<Int> { keepsRoom ? 2... : 1... }

    private func style(_ weight: Int) -> SpineType.Style {
        SpineType.Style(size: size, weight: weight, lineHeight: size * 1.22,
                        scaling: .text(SpineType.textStyle(forSize: size)))
    }
}

/// The sentence as the draft and the reference data write it.
struct SentenceLines {
    let draft: CompleteDraft
    /// The rows picked, in the order picked. One the lists do not hold yet has no words.
    let emotions: [EmotionWithPalette]
    let domains: [Domain]
    let isDark: Bool

    init(draft: CompleteDraft, emotions: [EmotionWithPalette], domains: [Domain], isDark: Bool) {
        self.draft = draft
        self.emotions = draft.emotionIds.compactMap { id in emotions.first { $0.id == id } }
        self.domains = draft.domainIds.compactMap { id in domains.first { $0.id == id } }
        self.isDark = isDark
    }

    func line(_ question: SentenceQuestion, size: CGFloat, isPast: Bool = false,
              keepsRoom: Bool = false) -> SentenceLine {
        let answer = answer(question)
        return SentenceLine(stem: SentenceCopy.stem(question, isAnswered: answer != nil), answer: answer,
                            size: size, isPast: isPast, keepsRoom: keepsRoom)
    }

    func link(_ question: SentenceQuestion, size: CGFloat) -> SentenceLine {
        var line = line(question, size: size)
        line.isLink = true
        return line
    }

    private func answer(_ question: SentenceQuestion) -> SentenceLine.Answer? {
        switch question {
        case .duration:
            guard let value = draft.intensity else {
                return .pale(SentenceCopy.duration(SentenceState.paleDuration))
            }
            return .given(AttributedString(localized: SentenceCopy.duration(value)))
        case .polarity:
            guard let value = draft.positiveness else {
                return .pale(SentenceCopy.polarity(SentenceState.palePolarity))
            }
            return .given(AttributedString(localized: SentenceCopy.polarity(value)))
        case .emotion:
            guard !emotions.isEmpty else { return nil }
            return .given(Self.list(emotions.map {
                (SentenceCopy.emotion($0.slug, name: $0.localizedName), $0.palette.word(isDark: isDark))
            }))
        case .domain:
            guard !domains.isEmpty else { return nil }
            var words = Self.list(domains.map {
                (SentenceCopy.domain($0.slug, name: $0.localizedName), Color.pebbles.primary)
            })
            words.foregroundColor = Color.pebbles.primary
            return .given(words)
        }
    }

    /// "a, b and c" as the language writes it, each in its colour.
    static func list(_ parts: [(words: String, color: Color)]) -> AttributedString {
        var joined = AttributedString(parts.map(\.words).formatted(.list(type: .and)))
        var rest = joined.startIndex
        for part in parts {
            guard let range = joined[rest...].range(of: part.words) else { continue }
            joined[range].foregroundColor = part.color
            rest = range.upperBound
        }
        return joined
    }
}

extension EmotionPalette {
    /// The family's colour where it reads on its own tint, else its deeper one: shame's grey does not.
    var ink: Color { Self.contrast(primaryHex, lightHex) >= 4 ? primary : shaded }

    /// The emotion's words, on the page or in a cell.
    func word(isDark: Bool) -> Color { isDark ? secondary : ink }

    private static func contrast(_ one: String, _ other: String) -> Double {
        let (high, low) = (max(luminance(one), luminance(other)), min(luminance(one), luminance(other)))
        return (high + 0.05) / (low + 0.05)
    }

    /// WCAG's relative luminance of `#RRGGBBAA`.
    private static func luminance(_ hex: String) -> Double {
        let value = Int(hex.dropFirst().prefix(6), radix: 16) ?? 0
        let channels = [16, 8, 0].map { shift -> Double in
            let part = Double((value >> shift) & 0xFF) / 255
            return part <= 0.03928 ? part / 12.92 : pow((part + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
    }
}
