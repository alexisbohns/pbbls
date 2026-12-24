import Foundation

/// `pebbles.visibility`, the older builds' copy of the moment's audience. Read
/// only, on the Path's rows, which carry no audience: it says whether a moment
/// is shared, not with whom (`people` is written there as `private`). This build
/// never sends it; `MomentSharing` is what the interface shows.
enum Visibility: String, Hashable, Decodable {
    case secret, `private`, `public`
}
