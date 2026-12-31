import Foundation

/// The Complete flow's screens: the sentence, then the end screen. No glyph
/// step: a pebble's glyph is derived from its collection or domain (D5).
enum CompleteStep: Hashable {
    case sentence
    case success
}
