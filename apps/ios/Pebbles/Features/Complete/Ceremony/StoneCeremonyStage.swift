import SwiftUI

/// The stone reveal ceremony's stone (#1691), drawn over the success step at one frame:
/// bottom to top, the hero waves, the lift shadow, the stone, its glint, the landing waves.
/// `centre` and `cell` are the hero slot and the landing slot in the stage's own space,
/// `bounds` its size. It takes no touch and says nothing to VoiceOver: the step does both.
///
/// No rings at rest, ever: only the ripple waves (`StoneRipple`) and the glint (`StoneGlint`).
/// Every resting stone is a picture drawn for its own size; one is scaled only in flight.
struct StoneCeremonyStage: View {
    let stone: SuccessStone
    let valence: Valence
    let frame: StoneCeremonyFrame
    let centre: CGRect
    let cell: CGRect
    let bounds: CGSize

    init(stone: SuccessStone, valence: Valence, frame: StoneCeremonyFrame, centre: CGRect, cell: CGRect,
         bounds: CGSize) {
        self.stone = stone
        self.valence = valence
        self.frame = frame
        self.centre = centre
        self.cell = cell
        self.bounds = bounds
    }

    private var hero: CGSize { StoneCeremonyLayout.heroSize(stone.size) }
    private var landing: CGSize { StoneCeremonyLayout.landingSize(stone.size) }

    /// The press's waves follow the stone: Act 1's are the hero's, at the centre;
    /// once the flight has begun they are the landing's, at the cell. The landing waves only start
    /// once the flight has ended, so none is drawn in between.
    private var atCell: Bool { frame.flight > 0 }

    var body: some View {
        let rect = StoneCeremonyLayout.flightRect(from: centre, to: cell, progress: frame.flight)
        ZStack(alignment: .topLeading) {
            heroWaves
            LitStoneLiftShadow(spec: stone.shadow, lift: frame.lift)
                .frame(width: rect.width, height: rect.height)
                .scaleEffect(frame.stoneScale)
                .position(x: rect.midX, y: rect.midY)
            stones(in: rect)
            glint(in: rect)
            landingWaves
        }
        .frame(width: bounds.width, height: bounds.height, alignment: .topLeading)
        .opacity(frame.stoneOpacity)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    // MARK: Layers

    /// Trimmed to the stage: they reach for the screen's edges (`heroWaveReach`).
    @ViewBuilder
    private var heroWaves: some View {
        if !atCell, !frame.press.waves.isEmpty, let geometry = StoneRingGeometry.forStone(valence, in: hero) {
            Color.clear
                .overlay(alignment: .topLeading) {
                    StoneRipple(geometry: geometry, stone: hero, waves: frame.press.waves,
                                reach: StoneCeremonyLayout.heroWaveReach(screenWidth: bounds.width,
                                                                         heroWidth: hero.width, wave: 0))
                        .position(x: centre.midX, y: centre.midY)
                }
                .frame(width: bounds.width, height: bounds.height)
                .clipped()
        }
    }

    @ViewBuilder
    private var landingWaves: some View {
        if atCell, !frame.press.waves.isEmpty, let geometry = StoneRingGeometry.forStone(valence, in: landing) {
            StoneRipple(geometry: geometry, stone: landing, waves: frame.press.waves,
                        reach: StoneMotion.Wave.reach[stone.size] ?? 5.6)
                .position(x: cell.midX, y: cell.midY)
        }
    }

    /// Both pictures stay in the tree from the first frame: the frame only scales and fades them.
    private func stones(in rect: CGRect) -> some View {
        let opacities = StoneCeremonyLayout.flightOpacities(frame.flight)
        return ZStack(alignment: .topLeading) {
            picture(stone.hero, size: hero, in: rect, opacity: opacities.hero)
            picture(stone.landing, size: landing, in: rect, opacity: opacities.landing)
        }
    }

    private func picture(_ inputs: StoneInputs, size: CGSize, in rect: CGRect, opacity: Double) -> some View {
        SuccessStonePicture(inputs: inputs, size: size)
            .equatable()
            .scaleEffect(frame.stoneScale * rect.width / size.width)
            .opacity(opacity)
            .position(x: rect.midX, y: rect.midY)
    }

    /// The sweep and the gem's spark, at rest on the cell only.
    @ViewBuilder
    private func glint(in rect: CGRect) -> some View {
        if frame.flight >= 1, let geometry = StoneRingGeometry.forStone(valence, in: landing) {
            StoneGlint(outline: geometry.outline, stone: landing, frame: frame.press,
                       strength: StoneGlintInk.strength(valence.polarity))
                .scaleEffect(frame.stoneScale)
                .position(x: rect.midX, y: rect.midY)
        }
    }
}
