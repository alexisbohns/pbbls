import CoreGraphics
import Foundation
import Testing
@testable import Pebbles

// Ported from apps/android/app/src/test/kotlin/app/pbbls/android/features/path/card/logic/CardFlightTest.kt
// at d53be9cf (its placeholder rule is `opensFlying` here), plus Reduce Motion and the
// missing rect (#1146 §Open and close), and FlightGeometry's FLIP.
@Suite("CardFlight (Android CardFlightTest.kt)")
@MainActor
struct CardFlightTests {
    private let slot = CGRect(x: 52, y: 300, width: 293, height: 330)
    private let rest = CGRect(x: 16, y: 100, width: 361, height: 700)

    private func request(face: CardFace = .recto, photo: Bool = true, pebble: Bool = true,
                         seeded: Bool = true, skin: String? = nil) -> HeldCardRequest {
        let id = UUID()
        let summary = MomentSummary(
            id: id, name: "Fountain", happenedAt: Vectors.at("2026-10-08T19:00:00Z"),
            createdAt: Vectors.at("2026-10-08T19:00:00Z"), firstSnapPath: photo ? "a/b.jpg" : nil,
            pebble: pebble ? MomentSummary.PebbleSummary(id: id, intensity: 2, positiveness: 1, visibility: .private,
                                                         emotion: nil, glyph: nil, souls: [], skin: skin) : nil)
        return HeldCardRequest(momentId: id, face: face, seed: seeded ? summary : nil, origin: .path)
    }

    @Test("a spine card flies whenever the Path draws it as an object")
    func spineCard() {
        #expect(CardFlight.spineCardFlies(drawsObject: true))
        #expect(!CardFlight.spineCardFlies(drawsObject: false))
    }

    /// Part C2 Decision 5: a bare moment's object flies to its page, as a pebble's does.
    @Test("a seeded recto press on a bare moment's object flies; verso, no rect and Reduce Motion fade")
    func bareOpensFlying() {
        let id = UUID()
        let words = MomentSummary(id: id, name: nil, happenedAt: Vectors.at("2026-10-08T19:00:00Z"),
                                  createdAt: Vectors.at("2026-10-08T19:00:00Z"), firstSnapPath: nil, pebble: nil,
                                  excerpt: "Rain on the window.")
        let recto = HeldCardRequest(momentId: id, face: .recto, seed: words, origin: .path)
        let verso = HeldCardRequest(momentId: id, face: .verso, seed: words, origin: .path)
        #expect(CardFlight.opensFlying(recto, sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(verso, sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(recto, sourceRect: nil, reduceMotion: false))
        #expect(!CardFlight.opensFlying(recto, sourceRect: slot, reduceMotion: true))
    }

    @Test("the held card flies while its recto shows, and fades otherwise")
    func heldCard() {
        #expect(CardFlight.heldCardFlies(showing: .recto, printing: false, leaving: false, reduceMotion: false))
        #expect(!CardFlight.heldCardFlies(showing: .verso, printing: false, leaving: false, reduceMotion: false))
        #expect(!CardFlight.heldCardFlies(showing: .recto, printing: true, leaving: false, reduceMotion: false))
        #expect(!CardFlight.heldCardFlies(showing: .recto, printing: false, leaving: true, reduceMotion: false))
        #expect(!CardFlight.heldCardFlies(showing: .recto, printing: false, leaving: false, reduceMotion: true))
    }

    @Test("an open flies only for a seeded recto press on an object with a measured slot")
    func opens() {
        #expect(CardFlight.opensFlying(request(), sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(request(face: .verso), sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(request(photo: false, skin: "classic"), sourceRect: slot, reduceMotion: false))
        // A bare moment's object flies to its page (part C2).
        #expect(CardFlight.opensFlying(request(pebble: false), sourceRect: slot, reduceMotion: false))
        #expect(CardFlight.opensFlying(request(photo: false, pebble: false), sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(request(seeded: false), sourceRect: slot, reduceMotion: false))
        #expect(!CardFlight.opensFlying(request(), sourceRect: nil, reduceMotion: false))
        #expect(!CardFlight.opensFlying(request(), sourceRect: slot, reduceMotion: true))
    }

    /// The flight follows the Path's own rule (`MomentObjects.drawsObject`):
    /// a photo-less moment drawn as an object flies from its slot.
    @Test("an open flies from every object the Path draws, photo or not")
    func opensFromObjects() {
        let stubs = MomentObjectStubs.registry
        #expect(CardFlight.opensFlying(request(photo: false, skin: "test-bare"), sourceRect: slot,
                                       reduceMotion: false, among: stubs))
        #expect(!CardFlight.opensFlying(request(photo: false, skin: "classic"), sourceRect: slot,
                                        reduceMotion: false, among: stubs))
        // No stored model draws the proposal, an object: it flies.
        #expect(CardFlight.opensFlying(request(photo: false), sourceRect: slot, reduceMotion: false, among: stubs))
        #expect(CardFlight.opensFlying(request(skin: "classic"), sourceRect: slot, reduceMotion: false, among: stubs))
        #expect(CardFlight.opensFlying(request(), sourceRect: slot, reduceMotion: false, among: stubs))
    }

    @Test("the FLIP starts on the slot, fill-width and top-leading, and ends at rest")
    func flip() {
        let start = FlightGeometry.transform(from: slot, to: rest, progress: 0)
        #expect(abs(start.scale - 293.0 / 361.0) < 1e-9)
        #expect(start.offset == CGSize(width: 36, height: 200))
        let end = FlightGeometry.transform(from: slot, to: rest, progress: 1)
        #expect(end.scale == 1 && end.offset == .zero)
        let half = FlightGeometry.transform(from: slot, to: rest, progress: 0.5)
        #expect(abs(half.scale - (293.0 / 361.0 + 1) / 2) < 1e-9)
        #expect(half.offset == CGSize(width: 18, height: 100))
    }

    @Test("a rest with no width does not transform")
    func noRest() {
        let none = FlightGeometry.transform(from: slot, to: .zero, progress: 0)
        #expect(none.scale == 1 && none.offset == .zero)
    }
}
