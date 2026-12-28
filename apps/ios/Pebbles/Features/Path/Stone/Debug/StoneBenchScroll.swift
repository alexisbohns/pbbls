#if DEBUG
import SwiftUI
import UIKit

/// The list of the gate (#1900, task 7): 800 kept stones through `StonePictureView`,
/// on pictures and a folder of their own. With a token it scrolls itself and writes
/// `Documents/scroll.json`.
///
/// What it measures is the main thread: the gaps between the frames a display link is
/// given while the scroll view's offset moves. Not a finger's touch handling or
/// deceleration, and not a hitch of the render server that leaves the main thread free:
/// Instruments tells those.
struct StoneBenchScroll: View {
    let token: String?
    let progress: (String) -> Void

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var driver = StoneBenchScrollDriver()

    var body: some View {
        Group {
            if let pictures = driver.pictures {
                list(pictures).id(driver.generation)
            } else {
                Color.clear
            }
        }
        .task {
            await driver.start(
                token: token, density: Double(min(displayScale, 3)), night: colorScheme == .dark, progress: progress)
        }
    }

    private func list(_ pictures: StonePictures) -> some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(driver.stones.indices, id: \.self) { index in
                    row(index, pictures)
                }
            }
            .background(StoneBenchScrollFinder { driver.scrollView = $0 })
        }
    }

    private func row(_ index: Int, _ pictures: StonePictures) -> some View {
        let stone = driver.stones[index]
        return HStack(spacing: 12) {
            StonePictureView(inputs: stone, size: Self.size(of: stone), pictures: pictures)
                .frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: "A moment of the list, number \(index)").font(.body)
                Text(verbatim: stone.families.joined(separator: " and ")).font(.footnote)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .frame(height: StoneBenchScrollDriver.rowHeight)
    }

    /// The frame of an outline at 56 points, as the screens' (337×270, 350×350, 335×400).
    private static func size(of stone: StoneInputs) -> CGSize {
        switch stone.intensity {
        case 1: CGSize(width: 56, height: 56 * 270 / 337)
        case 2: CGSize(width: 56, height: 56)
        default: CGSize(width: 56 * 335 / 400, height: 56)
        }
    }
}
#endif
