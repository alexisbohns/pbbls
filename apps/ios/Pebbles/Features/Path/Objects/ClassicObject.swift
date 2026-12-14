import SwiftUI

/// `classic`: today's card, the model every moment draws until it chose
/// another. A stub of the contract for now: the next part moves `SpineCardFace`
/// onto the snapshot and draws it here; no host draws this yet.
struct ClassicObject: MomentObject {
    static let slug = "classic"
    static let needs = MomentObjectNeeds(photo: .either, words: false, voice: false)

    /// The Spine card at its intensity's cap: width over height.
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat {
        let size = CardSizes.cardSize(intensity: snapshot.intensity, ratio: snapshot.photoRatio,
                                      column: .greatestFiniteMagnitude)
        return size.width / size.height
    }

    let snapshot: MomentObjectSnapshot
    let width: CGFloat
    let context: MomentObjectContext

    var body: some View {
        EmptyView()
    }
}
