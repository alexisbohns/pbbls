import SwiftUI

/// A success stone under the ceremony's moving frame. Equatable, so that a tick which
/// only moves or fades it does not build the drawing again.
struct SuccessStonePicture: View, Equatable {
    let inputs: StoneInputs
    let size: CGSize

    nonisolated static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.inputs == rhs.inputs && lhs.size == rhs.size
    }

    var body: some View {
        StonePictureView(inputs: inputs, size: size)
    }
}
