import CoreGraphics
import SwiftUI
import Testing
@testable import Pebbles

/// #1146 §Turn: `(t > 0.5 ? t − 1 : t) × 180°`, negative in LTR, mirrored in
/// RTL, so text is never mirrored; the eye 864 pt away; the fit keeps the near
/// edge inside the shell (decision 1).
@Suite("TurnGeometry")
struct TurnGeometryTests {
    private func degrees(_ t: Double, rtl: Bool = false) -> Double {
        TurnGeometry.angle(progress: t, rightToLeft: rtl).degrees
    }

    @Test("the angle at 0, 0.49, 0.51 and 1")
    func angle() {
        #expect(abs(degrees(0)) < 1e-9)
        #expect(abs(degrees(0.49) + 88.2) < 1e-9)
        #expect(abs(degrees(0.51) - 88.2) < 1e-9)
        #expect(abs(degrees(1)) < 1e-9)
    }

    @Test("right to left mirrors the angle")
    func rtl() {
        #expect(abs(degrees(0.25, rtl: true) - 45) < 1e-9)
        #expect(abs(degrees(0.25) + 45) < 1e-9)
    }

    @Test("the perspective puts the eye 864 pt from the larger side")
    func perspective() {
        #expect(abs(TurnGeometry.perspective(width: 361, height: 640) - 640 / 864) < 1e-9)
        #expect(abs(TurnGeometry.perspective(width: 500, height: 300) - 500 / 864) < 1e-9)
    }

    @Test("the fit is 1 at rest and smallest edge-on")
    func fit() {
        #expect(abs(TurnGeometry.fitScale(progress: 0, width: 361) - 1) < 1e-9)
        #expect(abs(TurnGeometry.fitScale(progress: 1, width: 361) - 1) < 1e-9)
        let edgeOn = TurnGeometry.fitScale(progress: 0.5, width: 361)
        #expect(abs(edgeOn - (1 - 180.5 / 864)) < 1e-9)
        #expect(edgeOn < TurnGeometry.fitScale(progress: 0.3, width: 361))
    }

    @Test("the panel's height runs from the recto's to the verso's with the turn, with no jump at the landing")
    func panelHeight() {
        // Recto up: it grows to the verso's height by the half, before the verso shows.
        #expect(TurnGeometry.versoShare(face: .recto, progress: 0) == 0)
        #expect(TurnGeometry.versoShare(face: .recto, progress: 0.25) == 0.5)
        #expect(TurnGeometry.versoShare(face: .recto, progress: 0.5) == 1)
        #expect(TurnGeometry.versoShare(face: .recto, progress: 0.8) == 1)
        // Verso committed: it holds while the verso is in front, then shrinks to the recto's.
        #expect(TurnGeometry.versoShare(face: .verso, progress: 0) == 1)
        #expect(TurnGeometry.versoShare(face: .verso, progress: 0.5) == 1)
        #expect(TurnGeometry.versoShare(face: .verso, progress: 0.75) == 0.5)
        #expect(TurnGeometry.versoShare(face: .verso, progress: 1) == 0)
        // Out-of-range progress is held.
        #expect(TurnGeometry.versoShare(face: .recto, progress: 1.4) == 1)
        #expect(TurnGeometry.versoShare(face: .verso, progress: -0.2) == 1)
        // A landing (recto at 1, then verso at 0) keeps the share, so the height never jumps.
        let landedFromRecto = TurnGeometry.versoShare(face: .recto, progress: 1)
        #expect(landedFromRecto == TurnGeometry.versoShare(face: .verso, progress: 0))
        #expect(TurnGeometry.panelHeight(recto: 400, verso: 600, versoShare: 0) == 400)
        #expect(TurnGeometry.panelHeight(recto: 400, verso: 600, versoShare: 1) == 600)
        #expect(TurnGeometry.panelHeight(recto: 400, verso: 600, versoShare: 0.5) == 500)
        // A verso shorter than the recto shrinks the panel the same way.
        #expect(TurnGeometry.panelHeight(recto: 600, verso: 400, versoShare: 0.25) == 550)
    }
}
