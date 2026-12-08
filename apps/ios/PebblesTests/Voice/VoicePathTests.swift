import Foundation
import Testing
@testable import Pebbles

/// The one place a voice object path is built (#1728): the bucket policy and
/// `save_moment` both require the lowercase `{user}/{voice}/voice.m4a`.
@Suite("Voice storage path")
struct VoicePathTests {

    @Test("an uppercase UUID pair yields the lowercase path")
    func pathIsLowercasedAndExact() throws {
        let user = try #require(UUID(uuidString: "6F7265EA-320E-4231-B94C-1F3F37BDF18C"))
        let voice = try #require(UUID(uuidString: "02886352-41ED-44FD-85D9-4211EEFAFFA3"))
        #expect(VoicePath.make(userId: user, voiceId: voice)
            == "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a")
    }
}
