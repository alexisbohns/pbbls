import CoreGraphics
import Observation
import SwiftUI

/// The image a leaning light last drew, and of which stone. A view that asks whether there is
/// one is told when that changes, not at each image.
@MainActor
@Observable
final class StoneLitImage {
    private(set) var job: StoneJob?
    fileprivate private(set) var image: CGImage?

    func show(_ image: CGImage, of job: StoneJob) {
        self.image = image
        if self.job != job { self.job = job }
    }

    func clear() {
        guard job != nil else { return }
        job = nil
        image = nil
    }
}

/// The lit image alone, so that each new one draws nothing else again.
struct StoneLitPicture: View {
    let lit: StoneLitImage

    var body: some View {
        if let image = lit.image {
            Image(decorative: image, scale: 1).resizable()
        }
    }
}
