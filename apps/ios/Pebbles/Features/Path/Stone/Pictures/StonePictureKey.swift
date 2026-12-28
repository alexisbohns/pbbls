import CryptoKit
import Foundation
import os

/// What names a kept picture.
enum StonePictureKey {
    /// The engine's version counts its own files, not `scripts/`: raise this when a
    /// change there moves a picture.
    static let revision = 1

    static let version = version(in: .main)

    static func version(in bundle: Bundle) -> String {
        struct File: Decodable { let engine: String }
        do {
            guard let url = bundle.url(forResource: "version", withExtension: "json") else {
                throw CocoaError(.fileNoSuchFile)
            }
            return "\(try JSONDecoder().decode(File.self, from: Data(contentsOf: url)).engine).\(revision)"
        } catch {
            Logger(subsystem: "app.pbbls.ios", category: "stones")
                .error("no engine version: \(error.localizedDescription, privacy: .public)")
            return "unknown.\(revision)"
        }
    }

    /// SHA-256 of every field of the job, the strokes included. Nil for a job that does
    /// not encode (a number that is not finite): its picture is not kept. Not for the
    /// main thread: a dense drawing is long.
    static func name(_ job: StoneJob) -> String? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        guard let data = try? encoder.encode(job) else { return nil }
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
}

/// A job as a key in memory. Its hash leaves the strokes' text out, so that the main
/// thread never reads a long drawing through to find a picture.
final class StoneMemoryKey: NSObject {
    let job: StoneJob

    init(_ job: StoneJob) {
        self.job = job
    }

    override var hash: Int {
        var hasher = Hasher()
        let inputs = job.inputs
        hasher.combine(inputs.pebbleId)
        hasher.combine(inputs.positiveness)
        hasher.combine(inputs.intensity)
        hasher.combine(inputs.families)
        hasher.combine(inputs.strokes?.count)
        hasher.combine(inputs.displayed)
        hasher.combine(job.density)
        hasher.combine(job.night)
        return hasher.finalize()
    }

    override func isEqual(_ object: Any?) -> Bool {
        guard let other = (object as? StoneMemoryKey)?.job else { return false }
        let (mine, theirs) = (job.inputs, other.inputs)
        // Numbers by their bits: a key with a NaN must still find itself.
        return mine.pebbleId == theirs.pebbleId
            && mine.positiveness == theirs.positiveness
            && mine.intensity == theirs.intensity
            && mine.families == theirs.families
            && mine.displayed == theirs.displayed
            && job.density.bitPattern == other.density.bitPattern
            && job.night == other.night
            && Self.same(mine.strokes, theirs.strokes)
    }

    private static func same(_ mine: [GlyphStroke]?, _ theirs: [GlyphStroke]?) -> Bool {
        guard let mine, let theirs else { return mine == nil && theirs == nil }
        return mine.elementsEqual(theirs) { $0.width.bitPattern == $1.width.bitPattern && $0.d == $1.d }
    }
}
