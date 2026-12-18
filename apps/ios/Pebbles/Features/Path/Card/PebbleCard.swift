import SwiftUI

/// The held card (#1146): a still shell (`SpineCardShell`) around a panel that
/// turns; the Path card scaled up, nothing added. Both faces are built and laid
/// out in one `FaceStack`, each `.compositingGroup()`; which is opaque is decided per frame from the
/// animated progress (`CardFaceVisibility`), and only the one in front speaks
/// to VoiceOver. The panel alone rotates on Y (`CardTurnEffect`).
///
/// Ways to turn: the turn button in the page's blocks (`MomentPageBlocks`, a 0.42 s spring, no
/// bounce), and a horizontal pan on the panel (`TurnPanFallback`, a
/// `UIPanGestureRecognizer` that leaves vertical drags to the scroll) measured
/// in its unrotated parent (a flick carries, a release past the half
/// completes, `TurnSettle`). For VoiceOver the page's button is the turn; the
/// card has no custom action. Under Reduce Motion the faces crossfade in 0.15 s
/// and a drag commits only on release.
///
/// A model that brings its own ground (`wearsCardShell` false) has no still
/// shell: the panel turns alone, its recto the bare object at `width`, its
/// verso the same `CardVerso` in its own `SpineCardShell` at the same width.
/// `FaceStack` is unchanged: the panel hugs the object at rest, eases to the
/// verso's height through the turn, and gives the verso at least the object's
/// height, so the back is the object's width and never shorter than it.
struct PebbleCard: View {
    let detail: MomentDetail
    let pebble: MomentDetail.Pebble
    let palette: EmotionPalette?
    /// The photo's ratio once probed; nil holds the square.
    let ratio: CGFloat?
    let width: CGFloat
    let domains: [Domain]
    let collectionGlyphs: [UUID: Glyph]
    let soulGlyphs: [String: [GlyphStroke]]
    let soulOrder: [String]
    let turn: CardTurnModel
    /// Mounts the pan recogniser over the panel. False in the references' and
    /// the lab's still: `ImageRenderer` draws a platform view as a placeholder
    /// over the whole panel. The page's button turns either way.
    var turnByDrag = true
    /// The print's timeline while the card prints into its place (E3); nil at rest.
    var print: Double?
    /// The verso stone's press, which the print plays at 0.45 (E3).
    var stonePress: StonePress?
    var focus: AccessibilityFocusState<CardFocus?>.Binding?
    /// Until the moment has landed (the card drawn from its seed, #1160), the
    /// pan does not turn the card (the page disables its button).
    var turnDisabled = false
    /// The model to draw; nil resolves the pebble's own (the references and the lab pass one).
    var model: (any MomentObject.Type)?
    /// The recto's pebble mark, 0 (absent) to 1 (laid): the mark's print lands it (part C2).
    var markLanding: Double = 1

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.layoutDirection) private var layoutDirection
    private var rightToLeft: Bool { layoutDirection == .rightToLeft }
    /// Reduce Motion never rotates: the progress the faces see stays 0. The
    /// panel's layout reads a 0/1 stand-in for the committed face instead.
    private var shownProgress: Double { reduceMotion ? 0 : turn.progress }

    var body: some View {
        let type = CardRecto.model(detail: detail, pebble: pebble, given: model)
        if type.wearsCardShell {
            SpineCardShell(emotion: palette, polarity: pebble.valence.polarity, intensity: pebble.intensity) {
                turning(type)
            }
            .accessibilityElement(children: .contain)
        } else {
            turning(type)
                .accessibilityElement(children: .contain)
        }
    }

    private func turning(_ type: any MomentObject.Type) -> some View {
        VStack(spacing: 0) {
            panel(type)
                .frame(width: width)
                .modifier(CardTurnEffect(progress: shownProgress, rightToLeft: rightToLeft))
                .overlay {
                    if turnByDrag {
                        TurnPanFallback(
                            onBegan: { !turnDisabled && print == nil && turn.startDrag() },
                            onChanged: { dx in
                                turn.drag(to: TurnSettle.progress(drag: dx, width: width,
                                                                  rightToLeft: rightToLeft),
                                          reduceMotion: reduceMotion)
                            },
                            onEnded: { dx, vx in release(translation: dx, velocity: vx) },
                            onCancelled: { if turn.cancelDrag() { settleBack() } }
                        )
                    }
                }
                // No turning while the card prints.
                .allowsHitTesting(print == nil)
        }
    }

    private func panel(_ type: any MomentObject.Type) -> some View {
        FaceStack(face: reduceMotion ? .recto : turn.face,
                  progress: reduceMotion ? (turn.face == .verso ? 1 : 0) : turn.progress) {
            face(.recto) {
                CardRecto(detail: detail, pebble: pebble, palette: palette, ratio: ratio, width: width,
                          soulGlyphs: soulGlyphs, soulOrder: soulOrder, focus: focus, model: type,
                          markLanding: markLanding)
            }
            face(.verso) {
                if type.wearsCardShell {
                    verso
                } else {
                    SpineCardShell(emotion: palette, polarity: pebble.valence.polarity, intensity: pebble.intensity) {
                        verso
                    }
                }
            }
        }
    }

    private var verso: some View {
        CardVerso(pebble: pebble, summary: MomentSummary(detail: detail), palette: palette, width: width,
                  domains: domains, collectionGlyphs: collectionGlyphs, print: print, stonePress: stonePress,
                  focus: focus)
    }

    private func face<Content: View>(_ role: CardFace, @ViewBuilder _ content: () -> Content) -> some View {
        content()
            .compositingGroup()
            .modifier(CardFaceVisibility(progress: shownProgress, isCommitted: turn.face == role))
            .accessibilityHidden(turn.front != role)
    }

    private func land() {
        CardTurnMotion.land(turn)
    }

    // MARK: - The drag

    private func release(translation: CGFloat, velocity: CGFloat) {
        let at = TurnSettle.progress(drag: translation, width: width, rightToLeft: rightToLeft)
        let turns = TurnSettle.turnsPerSecond(velocity: velocity, width: width, rightToLeft: rightToLeft)
        if reduceMotion {
            withAnimation(.easeInOut(duration: 0.15)) { _ = turn.release(at: at, velocity: turns, reduceMotion: true) }
            return
        }
        guard let settle = turn.release(at: at, velocity: turns, reduceMotion: false) else { return }
        withAnimation(.interpolatingSpring(duration: 0.35, bounce: 0, initialVelocity: settle.springVelocity),
                      completionCriteria: .logicallyComplete) {
            turn.progress = settle.target
        } completion: {
            land()
        }
    }

    /// A drag taken away (the scroll took it, the page left) reverts.
    private func settleBack() {
        withAnimation(.spring(duration: 0.21, bounce: 0), completionCriteria: .logicallyComplete) {
            turn.progress = 0
        } completion: {
            land()
        }
    }
}
