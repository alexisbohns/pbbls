import Foundation

/// The models' names as the picker shows them, keyed by slug (stack 3,
/// Decision 14): the row's labels and its VoiceOver value. Kept apart from
/// the models' own `displayName`, which their VoiceOver labels speak.
enum MomentObjectNames {
    /// The name for a slug; one this build does not know is named "Classic".
    static func name(for slug: String) -> LocalizedStringResource {
        switch slug {
        case InstantObject.slug: "Instant"
        case OldPrintObject.slug: "Old print"
        case TagObject.slug: "Tag"
        case TelegramObject.slug: "Telegram"
        case CassetteObject.slug: "Cassette"
        default: "Classic"
        }
    }
}
