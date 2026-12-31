import UIKit

/// Where keeping a moment starts (F1).
enum RecordEntry {
    /// "Start with a picture": the Path's "+" and Home's "New pebble".
    case start
    /// The moment page at once: the quick moment. The onboarding's hand-off
    /// brings its own prompt, which replaces the page's title and nothing else.
    case moment(prompt: LocalizedStringResource?)
    /// Home's camera: a photo just taken, and when. It is kept at once.
    case shot(UIImage, Date)

    var step: CaptureStep {
        switch self {
        case .start, .shot: .photo
        case .moment: .moment
        }
    }

    var prompt: LocalizedStringResource? {
        switch self {
        case .start, .shot: nil
        case .moment(let prompt): prompt
        }
    }
}
