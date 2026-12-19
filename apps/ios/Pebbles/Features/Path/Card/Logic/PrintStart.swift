import CoreGraphics
import Foundation

/// How a completion's print starts (#1146 §The print, Android's
/// `CardCompletionState.play`): the mark lands on the bare page's object
/// (part C2, Decision 10), so the print plays only with the whole object on
/// screen; `place` is that object's frame (`BareMomentPageID.object`). An
/// object on screen is printed on where it stands; one cut by the view's edge
/// or off it is scrolled into view first (to the top); one taller than the
/// view, or one not measured yet, crossfades, as Reduce Motion does.
enum PrintStart: Equatable {
    case print, scrollThenPrint, crossfade

    static func decide(place: CGRect?, viewport: CGRect?, reduceMotion: Bool) -> PrintStart {
        guard !reduceMotion, let place, let viewport else { return .crossfade }
        if place.height > viewport.height + 1 { return .crossfade }
        let whole = place.minY >= viewport.minY - 1 && place.maxY <= viewport.maxY + 1
        return whole ? .print : .scrollThenPrint
    }

    /// The face a print leaves the card on, and a restore mid-print lands on:
    /// the recto, where the mark was laid (part C2, Decision 9).
    static let endFace: CardFace = .recto

    /// D7: a relaunch that finds `printingFor` set for this moment lands the
    /// card at rest, recto up, rather than replaying the print.
    static func cutsShort(printingFor: UUID?, momentId: UUID, hasPebble: Bool) -> Bool {
        hasPebble && printingFor == momentId
    }
}
