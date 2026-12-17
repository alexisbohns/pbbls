import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// An announcement's page in the Lab, from a fixture log: a title, a summary
    /// and a markdown body, no cover image. Captured from a real window
    /// (`assertHostedMatches`): the page is a `ScrollView` in a `NavigationStack`.
    @Suite("Lab references") @MainActor
    struct LabReferences {
        private static let announcement: Log = {
            let body = "# Heading 1\\n\\nFirst paragraph with some **bold** text and a [link](https://example.com)."
                + "\\n\\n## Heading 2\\n\\nSecond paragraph after a heading. Lorem ipsum dolor sit amet, consectetur "
                + "adipiscing elit, sed do eiusmod tempor incididunt ut labore et dolore magna aliqua."
                + "\\n\\n### Heading 3\\n\\nThird paragraph under a smaller heading."
            let json = """
                {"id": "00000000-0000-4000-8000-000000000001", "species": "announcement", "platform": "ios",
                 "status": "shipped", "title_en": "A calmer palette", "title_fr": null,
                 "summary_en": "We rebuilt the colours around one warm paper and one quiet night.",
                 "summary_fr": null, "body_md_en": "\(body)", "body_md_fr": null, "cover_image_path": null,
                 "external_url": null, "published": true, "published_at": "2026-05-15T10:00:00Z",
                 "released_at": null, "created_at": "2026-05-15T10:00:00Z", "reaction_count": 0}
                """
            let decoder = JSONDecoder()
            decoder.dateDecodingStrategy = .iso8601
            do {
                return try decoder.decode(Log.self, from: Data(json.utf8))
            } catch {
                preconditionFailure("log fixture does not decode: \(error)")
            }
        }()

        @Test(arguments: ReferenceScheme.allCases)
        func announcementDetail(scheme: ReferenceScheme) {
            let view = NavigationStack { AnnouncementDetailView(log: Self.announcement, coverImageURL: nil) }
            ReferenceImage.assertHostedMatches(ScreenHost.wrap(view), named: "announcementDetail",
                                               config: ReferenceConfig(scheme: scheme))
        }
    }
}
