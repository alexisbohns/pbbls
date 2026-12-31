import Foundation

/// The words of the sentence (spec F27). A stem and its answer are two strings, on two lines: no code
/// joins them, so each language writes its own.
enum SentenceCopy {

    /// How an emotion reads after "I felt". A slug this build has no form for shows its name.
    static func emotion(_ slug: String, name: String, in bundle: Bundle = .main) -> String {
        bundle.localizedString(forKey: "sentence.emotion.\(slug)", value: name, table: nil)
    }

    /// How a domain reads after "It's about".
    static func domain(_ slug: String, name: String, in bundle: Bundle = .main) -> String {
        bundle.localizedString(forKey: "sentence.domain.\(slug)", value: name, table: nil)
    }

    static func duration(_ value: Int) -> LocalizedStringResource {
        switch value {
        case 3: "my month"
        case 2: "my week"
        default: "my day"
        }
    }

    static func polarity(_ value: Int) -> LocalizedStringResource {
        switch value {
        case 1: "positive"
        case -1: "negative"
        default: "neutral"
        }
    }

    /// A stem with nothing after it says that something is missing.
    static func stem(_ question: SentenceQuestion, isAnswered: Bool) -> LocalizedStringResource {
        switch question {
        case .duration: "This moment marked"
        case .polarity: "It was"
        case .emotion: isAnswered ? "I felt" : "I felt…"
        case .domain: isAnswered ? "It's about" : "It's about…"
        }
    }

    static func title(_ kind: SentenceChoices.DomainGroupKind) -> LocalizedStringResource {
        switch kind {
        case .people: "My people"
        case .own: "Me"
        case .days: "My days"
        case .world: "The world"
        }
    }
}
