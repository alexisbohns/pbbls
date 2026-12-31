import Foundation

/// The pages that keep a moment (F1, F3): the start page, then the moment page.
enum CaptureStep: Int, CaseIterable, Identifiable, Hashable {
    case photo
    case moment

    var id: Int { rawValue }
    var next: CaptureStep? { CaptureStep(rawValue: rawValue + 1) }
    var previous: CaptureStep? { rawValue == 0 ? nil : CaptureStep(rawValue: rawValue - 1) }
}
