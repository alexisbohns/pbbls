import Foundation
import Testing
@testable import Pebbles

/// `delete_moment` hands back the voice object paths next to the snap
/// prefixes (#1728); the client removes both, best-effort.
@Suite("delete_moment voice paths")
struct VoiceDeleteMomentTests {

    // swiftlint:disable line_length
    /// A body the linked project really returned for a moment with a voice note.
    private let captured = Data(#"""
    {"storage_paths": [], "voice_storage_paths": ["6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"]}
    """#.utf8)
    // swiftlint:enable line_length

    @Test("the captured body decodes its voice paths")
    func decodesVoicePaths() throws {
        let result = try JSONDecoder().decode(DeleteMomentResult.self, from: captured)
        #expect(result.storagePaths.isEmpty)
        #expect(result.voiceStoragePaths
            == ["6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"])
    }

    @Test("a body from an older server, without the key, has no voice paths")
    func olderServerHasNoVoicePaths() throws {
        let body = Data(#"{"storage_paths": ["u/a"]}"#.utf8)
        let result = try JSONDecoder().decode(DeleteMomentResult.self, from: body)
        #expect(result.storagePaths == ["u/a"])
        #expect(result.voiceStoragePaths.isEmpty)
    }
}
