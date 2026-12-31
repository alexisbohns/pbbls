import Foundation

extension CaptureStep {
    /// The page's title, or on the moment page the prompt the onboarding's hand-off chose (#1510 D9).
    func title(prompt: LocalizedStringResource?) -> LocalizedStringResource {
        switch self {
        case .photo:  return "New moment"
        case .moment: return prompt ?? "Your moment"
        }
    }
}
