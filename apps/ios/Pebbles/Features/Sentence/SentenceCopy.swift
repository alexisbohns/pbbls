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
}
