import Foundation
import Supabase
import Testing
@testable import Pebbles

/// The new photo of a shared moment (#1849): shown to whoever was named beside
/// the question, and to nobody else.
@Suite("A new photo on a shared moment")
@MainActor
struct NewPhotoSharingTests: KeepFixtures {
    private static let lea = UUID(), tom = UUID()

    @MainActor
    private final class Rig {
        let id = UUID()
        let pendings = PendingShares()
        /// Who the server says sees it.
        var now: MomentSharing
        var readFails = false
        /// One per write: nil answers, `lands` first writes.
        var faults: [(lands: Bool, error: Error)] = []
        var sent: [MomentSharing] = []
        var model: NewPhotoSharing!

        init(shown: MomentSharing, now: MomentSharing) {
            self.now = now
            model = NewPhotoSharing(momentId: id, shown: shown, store: .init(
                read: { [unowned self] in
                    if readFails { throw URLError(.notConnectedToInternet) }
                    return try KeepRow.make(SaveMomentPayload(), id: id, [
                        "audience": self.now.level.rawValue, "photos_shared": self.now.photosShared,
                        "audience_connection_ids": self.now.connectionIds.map(\.uuidString)
                    ])
                },
                setAudience: { [unowned self] asked in
                    sent.append(asked)
                    if let fault = faults.isEmpty ? nil : faults.removeFirst() {
                        if fault.lands { self.now = asked }
                        throw fault.error
                    }
                    self.now = asked
                }), pendings: pendings)
        }
    }

    private func people(_ ids: UUID..., photo: Bool = false) -> MomentSharing {
        MomentSharing(level: .people, connectionIds: Set(ids), photosShared: photo)
    }

    @Test("shown to whom the question named, or to fewer, and the app knows it")
    func sameOrFewer() async {
        for now in [people(Self.lea, Self.tom), people(Self.lea)] {
            let rig = Rig(shown: people(Self.lea, Self.tom), now: now)
            #expect(await rig.model.share())
            #expect(rig.sent.count == 1 && rig.now.photosShared && rig.now.connectionIds == now.connectionIds)
            #expect(rig.pendings.sharing(for: rig.id, otherwise: nil) == rig.now)
        }
        let back = Rig(shown: people(Self.lea), now: .onlyMe)
        #expect(await back.model.share())
        #expect(back.sent.isEmpty, "back at Me: nobody to show it to")
    }

    @Test("the moment now reaches more people: nothing is sent, and it asks again, naming them")
    func wider() async {
        let wider: [(MomentSharing, MomentSharing)] = [
            (people(Self.lea), people(Self.lea, Self.tom)), (people(Self.lea), people(Self.tom)),
            (people(Self.lea), MomentSharing(level: .connections)),
            (MomentSharing(level: .connections), MomentSharing(level: .public))
        ]
        for (shown, now) in wider {
            let rig = Rig(shown: shown, now: now)
            #expect(await !rig.model.share())
            #expect(rig.sent.isEmpty && rig.model.problem == .wider(now))
            // Yes: to those just named.
            #expect(await rig.model.shareWithShown())
            #expect(rig.sent.count == 1 && rig.now.level == now.level && rig.now.photosShared)
        }
    }

    @Test("wider still while the question was up: it asks once more")
    func widerTwice() async {
        let rig = Rig(shown: people(Self.lea), now: people(Self.lea, Self.tom))
        #expect(await !rig.model.share())
        rig.now = MomentSharing(level: .public)
        #expect(await !rig.model.shareWithShown())
        #expect(rig.sent.isEmpty && rig.model.problem == .wider(MomentSharing(level: .public)))
    }

    @Test("a refusal or a failed read leaves the photo private, and says so")
    func refused() async {
        let rig = Rig(shown: people(Self.lea), now: people(Self.lea))
        rig.faults = [(false, PostgrestError(code: "P0001", message: "not_authorized"))]
        #expect(await !rig.model.share())
        #expect(rig.model.problem == .failed && !rig.pendings.isUnchecked(rig.id))
        rig.readFails = true
        #expect(await !rig.model.share())
        #expect(rig.model.problem == .failed)
        rig.readFails = false
        #expect(await rig.model.share())
        #expect(rig.model.problem == nil)
    }

    @Test("a lost answer never says the photo is private, and leaves who sees it unknown")
    func lostAnswer() async {
        let rig = Rig(shown: people(Self.lea), now: people(Self.lea))
        rig.faults = [(true, URLError(.networkConnectionLost))]
        #expect(await !rig.model.share())
        #expect(rig.model.problem == .unsure && rig.pendings.isUnchecked(rig.id))
        rig.readFails = true
        #expect(await !rig.model.share())
        #expect(rig.model.problem == .unsure, "a later failure proves nothing of the first")
        rig.readFails = false
        #expect(await rig.model.share())
        #expect(rig.sent.count == 1, "it had landed: found, not sent again")
        #expect(rig.pendings.sharing(for: rig.id, otherwise: nil) == people(Self.lea, photo: true))
    }
}
