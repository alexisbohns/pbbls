import SwiftUI
import Testing
import UIKit
@testable import Pebbles

/// The full lists on screen, while the sentence over them grows with the picks.
@Suite("Sentence lists") @MainActor
struct SentenceListTests {
    private struct Page: View {
        let question: SentenceQuestion
        let draft: CompleteDraft
        let type: DynamicTypeSize

        var body: some View {
            let lines = SentenceLines(draft: draft, emotions: SentenceFixtures.emotions,
                                      domains: SentenceFixtures.domains, isDark: false)
            Group {
                if question == .emotion {
                    AllEmotionsSheet(lines: lines, name: nil, rows: SentenceFixtures.emotions, send: { _ in })
                } else {
                    AllDomainsSheet(lines: lines, rows: SentenceFixtures.domains, withPeople: false, send: { _ in })
                }
            }
            .dynamicTypeSize(type)
        }
    }

    /// Where the top of the list's content is on screen, and how much of the screen it leaves to the line.
    private struct Place: Equatable {
        let content: CGFloat
        let top: CGFloat
    }

    private static func list(in view: UIView) -> UIScrollView? {
        if let scroll = view as? UIScrollView, scroll.contentSize.height > scroll.bounds.height { return scroll }
        return view.subviews.lazy.compactMap(list).first
    }

    /// The list's place after each of `picks`. It opens on `first`, then is scrolled by `scrolled`.
    private func places(_ question: SentenceQuestion, first: [String] = [], picks: [[String]],
                        type: DynamicTypeSize = .large, scrolled: CGFloat = 0) async throws -> [Place] {
        let scene = try #require(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.frame = CGRect(x: 0, y: 0, width: 393, height: 790)
        let page = { (slugs: [String]) in
            var draft = CompleteDraft()
            let ids = slugs.map(SentenceFixtures.id)
            if question == .emotion { draft.emotionIds = ids } else { draft.domainIds = ids }
            return Page(question: question, draft: draft, type: type)
        }
        let host = UIHostingController(rootView: page(first))
        window.rootViewController = host
        window.isHidden = false
        defer { window.isHidden = true }
        try await Task.sleep(for: .milliseconds(200))
        let scroll = try #require(Self.list(in: host.view))
        scroll.contentOffset.y += scrolled
        var places: [Place] = []
        for slugs in picks {
            host.rootView = page(slugs)
            try await Task.sleep(for: .milliseconds(200))
            let content = scroll.convert(CGPoint.zero, to: window).y
            places.append(Place(content: content, top: scroll.convert(scroll.bounds, to: window).minY
                                + scroll.adjustedContentInset.top))
        }
        return places
    }

    private static let emotions = [[], ["embarrassed"], ["embarrassed", "indifferent"], ["embarrassed"], []]
    private static let domains = [[], ["friends"], ["friends", "work"], ["friends", "work", "currentevents"], []]

    @Test(arguments: [SentenceQuestion.emotion, .domain], [DynamicTypeSize.large, .accessibility2])
    func noPickMovesTheAnswers(question: SentenceQuestion, type: DynamicTypeSize) async throws {
        for scrolled in [CGFloat(0), 120] {
            let places = try await places(question, picks: question == .emotion ? Self.emotions : Self.domains,
                                          type: type, scrolled: scrolled)
            #expect(Set(places.map(\.content)).count == 1)
            // The line did grow, and the list can still be pulled out from under it.
            #expect(places.map(\.top).max() ?? 0 > places[0].top)
        }
    }

    /// A list at its top has nothing above to show: it follows the line back up.
    @Test func aShorterLineLeavesNoHoleOverTheList() async throws {
        let three = Self.domains[3]
        let places = try await places(.domain, first: three, picks: [three, []])
        #expect(places[1].top < places[0].top)
        #expect(places.allSatisfy { abs($0.content - $0.top) < 0.5 })
    }
}
