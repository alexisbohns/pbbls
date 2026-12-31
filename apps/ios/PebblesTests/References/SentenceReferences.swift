import SwiftUI
import Testing
@testable import Pebbles

extension References {
    /// The sentence (spec F17 to F22), question by question, and the two full lists.
    @Suite("Sentence references") @MainActor
    struct SentenceReferences {
        private static let phone = CGSize(width: ReferenceConfig.phoneWidth, height: 790)
        /// An iPhone SE under its status bar.
        private static let small = CGSize(width: 375, height: 647)
        private static let everyone: Set<ReferenceLocale> = [.en, .fr]

        private struct Signs: Decodable {
            let signs: [String: [String]]
        }

        /// The live signs, read where the database keeps them: the simulator shares the host's files.
        private static let domains: [Domain] = {
            var url = URL(fileURLWithPath: #filePath)
            for _ in 0..<5 { url.deleteLastPathComponent() }
            url.append(path: "packages/supabase/reference/domain-signs.json")
            let signs = (try? Data(contentsOf: url)).flatMap { try? JSONDecoder().decode(Signs.self, from: $0) }
            return SentenceFixtures.domains.map { domain in
                Domain(id: domain.id, slug: domain.slug, name: domain.name, label: domain.label,
                       strokes: signs?.signs[domain.slug]?.map { GlyphStroke(d: $0, width: 6) },
                       viewBox: "0 0 200 200")
            }
        }()

        /// What each picture is of.
        private struct Scene {
            var question = SentenceQuestion.duration
            var draft = CompleteDraft()
            var hasPeople = true
            var size = phone
            var failure: SentenceFailure?
            var hasLists = true
        }

        private static func draft(_ intensity: Int?, _ polarity: Int?, _ emotions: [String] = [],
                                  _ domains: [String] = []) -> CompleteDraft {
            var draft = CompleteDraft()
            draft.intensity = intensity
            draft.positiveness = polarity
            draft.emotionIds = emotions.map(SentenceFixtures.id)
            draft.domainIds = domains.map(SentenceFixtures.id)
            return draft
        }

        private static func host<V: View>(_ size: CGSize, hasLists: Bool = true,
                                          @ViewBuilder _ content: () -> V) async -> some View {
            let supabase = SupabaseService()
            let refs = ReferenceDataService(client: supabase.client)
            let palettes = EmotionPaletteService(client: supabase.client)
            if hasLists {
                refs.replace(domains: domains, souls: SoulFixtures.sixteen, collections: [])
                palettes.replace(rows: SentenceFixtures.emotions)
            } else {
                // The tests' address answers nothing: both have failed.
                await refs.load()
                await palettes.load()
            }
            return content()
                .frame(width: size.width, height: size.height)
                .background(Color.pebbles.surface)
                .environment(refs)
                .environment(palettes)
        }

        private static func page(_ scene: Scene) async -> some View {
            await host(scene.size, hasLists: scene.hasLists) {
                SentenceView(
                    state: SentenceState(question: scene.question, draft: scene.draft),
                    withPeople: scene.hasPeople, name: String(localized: "Coffee with Léa"),
                    people: scene.hasPeople ? [SoulFixtures.sixteen[2].id] : [],
                    end: SentenceEnd(label: "See my pebble", failure: scene.failure) {},
                    actions: SentenceActions(answer: { _ in }, send: { _ in }, closeAll: {}, back: {}, close: {}))
            }
        }

        private static func height(_ size: CGSize) -> CGFloat {
            let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
            return size.height + (scene?.windows.first?.safeAreaInsets.top ?? 0)
        }

        private static let pages: [(String, Scene)] = [
            ("duration", Scene()),
            ("polarity", Scene(question: .polarity, draft: draft(2, nil))),
            ("emotion", Scene(question: .emotion, draft: draft(2, 1))),
            ("emotionOne", Scene(question: .emotion, draft: draft(2, 1, ["proud"]))),
            ("emotionTwo", Scene(question: .emotion, draft: draft(3, -1, ["ashamed", "calm"]))),
            ("domainWithPeople", Scene(question: .domain, draft: draft(2, 1, ["proud"]))),
            ("domainNobody", Scene(question: .domain, draft: draft(2, 1, ["proud"]), hasPeople: false)),
            ("domainThree", Scene(question: .domain, draft: draft(2, 1, ["joyful", "amazed"],
                                                                   ["friends", "work", "currentevents"]))),
            ("domainFailed", Scene(question: .domain, draft: draft(2, 1, ["proud"], ["friends", "work"]),
                                   failure: SentenceFailure(URLError(.networkConnectionLost)))),
            ("noLists", Scene(question: .emotion, draft: draft(2, 1), hasLists: false))
        ]

        @Test(arguments: ReferenceScheme.allCases)
        func questions(scheme: ReferenceScheme) async {
            for (name, scene) in Self.pages {
                ReferenceImage.renderHostedAndSave(
                    await Self.page(scene), named: name,
                    config: ReferenceConfig(scheme: scheme, locales: Self.everyone),
                    height: Self.height(scene.size))
            }
        }

        @Test(arguments: [DynamicTypeSize.large, .accessibility2])
        func small(type: DynamicTypeSize) async {
            for (name, page) in Self.pages {
                var scene = page
                scene.size = Self.small
                ReferenceImage.renderHostedAndSave(
                    await Self.page(scene), named: name + "Small",
                    config: ReferenceConfig(scheme: .paper, locales: Self.everyone, dynamicType: type),
                    height: Self.height(scene.size))
            }
        }

        private static func lists(_ config: ReferenceConfig, size: CGSize, suffix: String) async {
            let isDark = config.scheme.colorScheme == .dark
            let lines = { (draft: CompleteDraft) in
                SentenceLines(draft: draft, emotions: SentenceFixtures.emotions, domains: domains, isDark: isDark)
            }
            let picked = draft(2, 1, ["proud"], ["friends", "work"])
            let name = String(localized: "Coffee with Léa")
            let emotions = SentenceFixtures.emotions
            let save = { (view: AnyView, name: String, height: CGFloat) in
                ReferenceImage.renderHostedAndSave(view, named: name + suffix, config: config,
                                                   height: Self.height(CGSize(width: size.width, height: height)))
            }
            save(AnyView(await host(size) {
                AllEmotionsSheet(lines: lines(picked), name: name, rows: emotions, send: { _ in })
            }), "allEmotions", size.height)
            save(AnyView(await host(size) {
                AllDomainsSheet(lines: lines(picked), rows: domains, withPeople: true, send: { _ in })
            }), "allDomains", size.height)
            // Another line, taken while the list is up.
            save(AnyView(await host(size) {
                Growing(draft: draft(2, 1, ["joyful"]), then: draft(2, 1, ["joyful", "amazed"])) {
                    AllEmotionsSheet(lines: lines($0), name: name, rows: emotions, send: { _ in })
                }
            }), "allEmotionsGrown", size.height)
            save(AnyView(await host(size) {
                Growing(draft: draft(2, 1, [], ["health"]),
                        then: draft(2, 1, [], ["health", "selfcare", "spirituality"])) {
                    AllDomainsSheet(lines: lines($0), rows: domains, withPeople: false, send: { _ in })
                }
            }), "allDomainsGrown", size.height)
            // Over the keyboard.
            let over = CGSize(width: size.width, height: size.height - 300)
            for (query, title) in [("so", "search"), ("zzz", "searchNothing")] {
                save(AnyView(await host(over) {
                    AllEmotionsSheet(lines: lines(draft(2, 1)), name: name, rows: emotions, send: { _ in },
                                     query: query)
                }), title, over.height)
            }
        }

        @Test(arguments: ReferenceScheme.allCases)
        func fullLists(scheme: ReferenceScheme) async {
            await Self.lists(ReferenceConfig(scheme: scheme, locales: Self.everyone), size: Self.phone, suffix: "")
        }

        @Test(arguments: [DynamicTypeSize.large, .accessibility2])
        func fullListsSmall(type: DynamicTypeSize) async {
            await Self.lists(ReferenceConfig(scheme: .paper, locales: Self.everyone, dynamicType: type),
                             size: Self.small, suffix: "Small")
        }
    }
}

/// A list opened on `draft`, then given `then` while it is up: the sentence grows, the answers stay.
private struct Growing<List: View>: View {
    @State var draft: CompleteDraft
    let then: CompleteDraft
    @ViewBuilder let list: (CompleteDraft) -> List

    var body: some View {
        // A timer: the capture turns the run loop, and no task runs meanwhile.
        list(draft).onAppear {
            Timer.scheduledTimer(withTimeInterval: 0.1, repeats: false) { _ in
                MainActor.assumeIsolated { draft = then }
            }
        }
    }
}
