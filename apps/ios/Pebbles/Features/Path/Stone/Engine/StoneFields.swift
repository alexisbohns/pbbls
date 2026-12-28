import Compression
import Foundation

/// The nine outlines' precomputed fields, shipped gzipped.
enum StoneFields {
    /// Nine optical centres (pairs of doubles), then four planes of 256² bytes for each shape.
    private static let length = 9 * 2 * 8 + 9 * 4 * 256 * 256

    static func load(from bundle: Bundle) throws -> Data {
        guard let url = bundle.url(forResource: "fields-v2", withExtension: "bin") else {
            throw StoneEngineError.unavailable
        }
        return try unpack(Data(contentsOf: url))
    }

    /// The system's Compression reads raw deflate only, so gzip's header and trailer are stepped over here.
    static func unpack(_ file: Data) throws -> Data {
        let bytes = [UInt8](file)
        let broken = StoneEngineError.script("stones: the fields file is not the gzip it should be")
        guard bytes.count > 18, bytes[0] == 0x1f, bytes[1] == 0x8b, bytes[2] == 8 else { throw broken }
        let flags = bytes[3]
        var start = 10
        if flags & 4 != 0 { start += 2 + Int(bytes[10]) + Int(bytes[11]) << 8 }
        // A file name, then a comment, each ended by a zero.
        for flag: UInt8 in [8, 16] where flags & flag != 0 {
            while start < bytes.count, bytes[start] != 0 { start += 1 }
            start += 1
        }
        if flags & 2 != 0 { start += 2 }
        guard start < bytes.count - 8 else { throw broken }

        // One byte more than expected, so that a longer content shows.
        var out = Data(count: length + 1)
        let written = out.withUnsafeMutableBytes { target in
            bytes.withUnsafeBufferPointer { source in
                guard let to = target.bindMemory(to: UInt8.self).baseAddress, let from = source.baseAddress else {
                    return 0
                }
                return compression_decode_buffer(
                    to, length + 1, from + start, bytes.count - 8 - start, nil, COMPRESSION_ZLIB)
            }
        }
        guard written == length else {
            throw StoneEngineError.script("stones: the fields unpack to \(written) bytes, not \(length)")
        }
        out.count = length
        return out
    }
}
