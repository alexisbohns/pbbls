import Foundation

/// The held card's own copy (#1146 §Strings). Dotted keys, as `domain.*.name`,
/// because plain words like "Moment" collide with literal keys that have other uses.
/// Reused copy (`Visibility.label` / `explanation`, `Valence.headline`, "Edit
/// moment", "Edit pebble", "Delete", "Make it a pebble", "Share", "Back",
/// "More") keeps its own keys. New pattern, named in the E1a PR.
enum CardStrings {
    static let collectionsA11y = LocalizedStringResource(
        "card.collections.a11y", defaultValue: "Collections", comment: "VoiceOver: before the band's collection names")
    static let blockHeading = LocalizedStringResource(
        "card.block.heading", defaultValue: "Your pebble",
        comment: "VoiceOver: announced when a completion lands on the pebble block")
    static let placeStartedKicker = LocalizedStringResource(
        "bare.place.startedKicker", defaultValue: "You started this",
        comment: "Bare moment: the line over the Continue button when a Complete draft waits for it")
}
