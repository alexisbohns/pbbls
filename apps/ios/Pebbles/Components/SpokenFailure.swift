import SwiftUI

/// A failure VoiceOver would not hear by itself. Whoever learns of it says it, there and only there:
/// it is then said once, however often its line is drawn, hidden or drawn again.
enum SpokenFailure {
    @MainActor static func say(_ text: String) {
        var words = AttributedString(text)
        // Over what VoiceOver reads of the page that the failure opens or changes.
        words.accessibilitySpeechAnnouncementPriority = .high
        AccessibilityNotification.Announcement(words).post()
    }
}
