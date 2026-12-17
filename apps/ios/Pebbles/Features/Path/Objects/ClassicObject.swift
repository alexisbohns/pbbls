import SwiftUI

/// `classic`: today's card, the model every moment draws until it chose
/// another. It draws `SpineCardFace` as the Spine and the held card's recto
/// did before the contract: the Path form at `u = min(width / 70, 4.4)` with
/// the voice mark in the rail; the opened form at `CardLayout.u`, with
/// `CardSlip` in place of a missing photo and no voice mark (the page shows
/// the player). The hosts keep the shell, the sizing, the ratio's ease, the
/// frame registry and the accessibility containers.
///
/// A photo-less moment on the Path is not drawn here: `SpinePebble` gives it
/// `SpineEntry`, the Path's text line.
struct ClassicObject: MomentObject {
    static let slug = "classic"
    static let displayName: LocalizedStringResource = "Card"
    static let wearsCardShell = true
    static let needs = MomentObjectNeeds(photo: .either, words: false, voice: false)

    /// The Spine card at its intensity's cap, width over height, from
    /// `CardSizes` (its width rule and its approximate height: the chrome
    /// counted as 123 pt, exact only at u = 4.4). Not what the card measures
    /// once laid out: the title and the people line add height that depends on
    /// their text, and the shell adds its edge. No host sizes `classic` from
    /// this; the Spine sizes it with `CardSizes` at its column, the held card
    /// at its width.
    static func aspect(for snapshot: MomentObjectSnapshot) -> CGFloat {
        let size = CardSizes.cardSize(intensity: snapshot.intensity, ratio: snapshot.photoRatio,
                                      column: .greatestFiniteMagnitude)
        return size.width / size.height
    }

    /// The card unit: capped at 4.4 on the Path (#1130), a uniform scale of
    /// the Spine card on the opened page (#1146).
    static func u(width: CGFloat, form: MomentObjectForm) -> CGFloat {
        switch form {
        case .path: min(width / 70, 4.4)
        case .opened: CardLayout.u(cardWidth: width)
        }
    }

    let snapshot: MomentObjectSnapshot
    let width: CGFloat
    let context: MomentObjectContext

    @Environment(\.colorScheme) private var scheme

    /// A moment with no pebble wears the blank ramp; an unknown emotion the brand's.
    private var stone: StonePalette { SpineColors.palette(context.palette, isBlank: !snapshot.hasPebble) }

    var body: some View {
        let u = Self.u(width: width, form: context.form)
        let opened = context.form == .opened
        SpineCardFace(snapshot: snapshot, palette: stone, ratio: snapshot.photoRatio, width: width, u: u,
                      soulNames: context.soulNames, soulGlyphs: context.soulGlyphs, soulOrder: context.soulOrder,
                      namedInFull: context.namedInFull, accessible: context.accessible,
                      slip: opened && !snapshot.hasPhoto ? AnyView(slip(u: u)) : nil,
                      titleFocus: context.titleFocus, marksVoice: !opened)
    }

    /// The opened page's photo-less face (F3): the name in the valence's cut.
    private func slip(u: CGFloat) -> some View {
        let name = snapshot.name.flatMap { $0.isEmpty ? nil : $0 } ?? SpineCopy.untitled(locale: SpineStrings.appLocale)
        let cut = EntryTypes.entryType(intensity: snapshot.intensity, valence: snapshot.valence.positiveness).name
        return CardSlip(name: name, cut: cut, spot: SpineColors.spot(stone, scheme: scheme), u: u,
                        focus: context.titleFocus)
    }
}
