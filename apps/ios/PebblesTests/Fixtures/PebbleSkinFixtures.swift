import Foundation

// swiftlint:disable line_length

/// Rows of `path_moments` and `v_moments_full` as the database emits them once
/// `pebbles.skin` and `path_moments.excerpt` exist (migration 20261214120000):
/// jsonb key order and `"key": value` spacing inside `pebble`, PostgREST's
/// compact row around it, `excerpt` as the last column. Today's production
/// shape (no `skin`, no `excerpt`) is `MomentFixtures.Captured`. No Android or
/// web writer of `skin` exists yet, so the foreign shapes are the database's:
/// the key absent, `null`, a known slug and a slug this build does not know.
/// Never reformat these.
enum PebbleSkinFixtures {

    /// A `path_moments` row whose pebble carries `"skin": <skinLiteral>`.
    static func pathRow(skinLiteral: String) -> Data {
        Data(#"""
[{"id":"daa2a992-16d1-459a-90d0-e3d42fb863a9","name":"Coffee","happened_at":"2026-10-12T08:30:00+00:00","created_at":"2026-10-13T00:12:41.376669+00:00","first_snap_path":null,"pebble":{"id": "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", "skin": \#(skinLiteral), "glyph": null, "souls": [{"id": "91034f33-4240-4842-8236-4d797c46ac30", "name": "Ana", "glyph_id": null}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted"}, "intensity": 2, "visibility": "private", "positiveness": 1},"has_voice":false,"excerpt":"Coffee with Ana before the train."}]
"""#.utf8)
    }

    /// A `v_moments_full` row whose pebble carries `"skin": <skinLiteral>`.
    static func detailRow(skinLiteral: String) -> Data {
        Data(#"""
{"id":"daa2a992-16d1-459a-90d0-e3d42fb863a9","user_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","name":"Coffee","description":"Coffee with Ana before the train.","happened_at":"2026-10-12T08:30:00+00:00","hidden_at":null,"created_at":"2026-10-13T00:12:41.376669+00:00","updated_at":"2026-10-13T00:12:41.376669+00:00","snaps":[],"pebble":{"id": "bdbc0b70-f8db-46ef-873f-f93a1ccd72dc", "skin": \#(skinLiteral), "cards": [], "glyph": null, "souls": [{"id": "91034f33-4240-4842-8236-4d797c46ac30", "name": "Ana"}], "domains": [{"id": "574216e8-8a96-9059-b3de-cfa568b76016", "name": "Passions", "slug": "hobbies", "label": "Self-actualization"}], "emotion": {"id": "332cabe9-c76d-d737-bba6-f2d7024de808", "name": "Disgust", "slug": "disgusted", "color": "#8E4242"}, "intensity": 2, "created_at": "2026-10-13T00:12:41.550659+00:00", "emotion_id": "332cabe9-c76d-d737-bba6-f2d7024de808", "updated_at": "2026-10-13T00:12:41.550659+00:00", "visibility": "private", "collections": [], "positiveness": 1},"voice":null}
"""#.utf8)
    }

    /// `path_moments` rows: an excerpt, a null excerpt, and a moment with no
    /// pebble that still has its excerpt.
    static let pathExcerpts = Data(#"""
[{"id":"da733068-331e-4152-b382-551fe60f1328","name":"Voice note on the train","happened_at":"2026-12-08T08:15:00+00:00","created_at":"2026-12-08T00:36:37.075622+00:00","first_snap_path":null,"pebble":null,"has_voice":true,"excerpt":"The rails hummed all the way to Lyon and I"},
 {"id":"1ef1025f-74da-4e82-939f-0edcbc94636b","name":"Quiet morning","happened_at":"2026-12-08T07:00:00+00:00","created_at":"2026-12-08T00:36:37.14683+00:00","first_snap_path":null,"pebble":null,"has_voice":false,"excerpt":null}]
"""#.utf8)
}

// swiftlint:enable line_length
